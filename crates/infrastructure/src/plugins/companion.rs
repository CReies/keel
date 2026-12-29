//! The file of a companion: its card and a picture. Nothing in it runs.

use super::package::{Broken, card, part, unzip};
use base64::{Engine, engine::general_purpose::STANDARD};
use keel_application::companions::KeptCompanion;
use keel_domain::plugins::PluginKind;
use keel_domain::plugins::companion::HEIGHT;

/// Drawings this small take a few kB.
const MAX_PICTURE: u64 = 128 * 1024;
pub const PICTURE: &str = "companion.png";

const SIGNATURE: &[u8] = b"\x89PNG\r\n\x1a\n";
/// What a drawing needs. The rest (who made it, where, how it moves) is left out.
const KEPT: [&[u8]; 5] = [b"IHDR", b"PLTE", b"tRNS", b"IDAT", b"IEND"];

pub fn open(file: &[u8]) -> Result<KeptCompanion, Broken> {
    let mut zip = unzip(file)?;
    let manifest = card(&mut zip)?;
    let card = match (&manifest.kind, &manifest.companion) {
        (PluginKind::Companion, Some(card)) => card,
        _ => return Err(Broken::NotACompanion),
    };
    let picture = part(&mut zip, PICTURE, MAX_PICTURE).map_err(|e| match e {
        Broken::TooLarge => Broken::Picture("it is larger than 128 kB".into()),
        e => e,
    })?;
    let picture = clean(&picture, (card.width(), HEIGHT)).map_err(Broken::Picture)?;
    Ok(KeptCompanion { picture: STANDARD.encode(picture), manifest })
}

/// The same picture with only what draws it. It has to measure what its card says.
fn clean(png: &[u8], size: (u32, u32)) -> Result<Vec<u8>, String> {
    let mut rest = png.strip_prefix(SIGNATURE).ok_or("it is not a PNG")?;
    let mut out = SIGNATURE.to_vec();
    let mut is_first = true;
    let mut has_drawing = false;
    loop {
        let (kind, chunk, next) = chunk(rest).ok_or("it is cut short")?;
        if is_first != (kind == b"IHDR") {
            return Err("it does not start as a PNG".into());
        }
        if is_first && measures(chunk) != Some(size) {
            let (width, height) = size;
            return Err(format!("it has to measure {width} × {height} pixels, by `frames`"));
        }
        if KEPT.contains(&kind) {
            out.extend_from_slice(chunk);
        }
        has_drawing |= kind == b"IDAT";
        if kind == b"IEND" {
            return if has_drawing { Ok(out) } else { Err("it has no drawing".into()) };
        }
        (is_first, rest) = (false, next);
    }
}

type Chunk<'a> = (&'a [u8], &'a [u8], &'a [u8]);

/// Its kind, the whole of it and what comes after it.
fn chunk(from: &[u8]) -> Option<Chunk<'_>> {
    let length = usize::try_from(number(from, 0)?).ok()?;
    // Its length, its kind and its sum go around.
    let (whole, next) = from.split_at_checked(length.checked_add(12)?)?;
    Some((whole.get(4..8)?, whole, next))
}

fn measures(header: &[u8]) -> Option<(u32, u32)> {
    Some((number(header, 8)?, number(header, 12)?))
}

fn number(bytes: &[u8], at: usize) -> Option<u32> {
    Some(u32::from_be_bytes(bytes.get(at..at.checked_add(4)?)?.try_into().ok()?))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn chunk(kind: &[u8], data: &[u8]) -> Vec<u8> {
        let length = u32::try_from(data.len()).unwrap().to_be_bytes();
        [&length, kind, data, &[0; 4]].concat()
    }

    fn png(chunks: &[Vec<u8>]) -> Vec<u8> {
        [SIGNATURE, &chunks.concat()].concat()
    }

    fn header(width: u32, height: u32) -> Vec<u8> {
        chunk(
            b"IHDR",
            &[&width.to_be_bytes()[..], &height.to_be_bytes(), &[8, 6, 0, 0, 0]].concat(),
        )
    }

    #[test]
    fn only_what_draws_it_is_kept() {
        let (head, body, end) = (header(128, 26), chunk(b"IDAT", b"dots"), chunk(b"IEND", b""));
        let text = chunk(b"tEXt", b"Author\0Someone");
        let whole = png(&[head.clone(), text, body.clone(), end.clone(), b"more".to_vec()]);
        assert_eq!(clean(&whole, (128, 26)), Ok(png(&[head, body, end])));
    }

    #[test]
    fn what_is_not_that_picture_says_why() {
        let (body, end) = (chunk(b"IDAT", b"dots"), chunk(b"IEND", b""));
        let says = |png: &[u8], why: &str| {
            let said = clean(png, (128, 26)).unwrap_err();
            assert!(said.contains(why), "{said}");
        };
        says(b"GIF89a", "not a PNG");
        says(&png(&[header(64, 26), body.clone(), end.clone()]), "128 × 26");
        says(&png(&[body.clone(), end.clone()]), "start");
        says(&png(&[header(128, 26), end]), "no drawing");
        says(&png(&[header(128, 26), body]), "cut short");
        says(&png(&[vec![0xff; 40]]), "cut short");
    }
}
