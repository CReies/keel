/// What is not shown is only downloaded.
pub const OTHER: &str = "application/octet-stream";

/// By its first bytes, like the photos of the assistant: what the device says it is does not count.
/// These are the only ones the browser opens inside Keel, and none of them can run anything there.
pub fn mime_of(bytes: &[u8]) -> &'static str {
    match bytes {
        [0xFF, 0xD8, 0xFF, ..] => "image/jpeg",
        [0x89, b'P', b'N', b'G', ..] => "image/png",
        [b'R', b'I', b'F', b'F', _, _, _, _, b'W', b'E', b'B', b'P', ..] => "image/webp",
        [b'%', b'P', b'D', b'F', b'-', ..] => "application/pdf",
        _ => OTHER,
    }
}
