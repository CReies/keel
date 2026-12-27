/// Leaves only the last four digits of the card numbers.
pub fn mask_cards(text: &str) -> String {
    let chars: Vec<char> = text.chars().collect();
    let mut out = String::with_capacity(text.len());
    let mut i = 0;
    while i < chars.len() {
        if !chars[i].is_ascii_digit() {
            out.push(chars[i]);
            i += 1;
            continue;
        }
        // Digits in groups, with a single space or hyphen between them.
        let (start, mut digits, mut groups) = (i, vec![], vec![0_usize]);
        while i < chars.len() {
            if let Some(d) = chars[i].to_digit(10) {
                digits.push(d);
                *groups.last_mut().unwrap_or(&mut 0) += 1;
            } else if matches!(chars[i], ' ' | '-')
                && chars.get(i + 1).is_some_and(char::is_ascii_digit)
            {
                groups.push(0);
            } else {
                break;
            }
            i += 1;
        }
        let shape = matches!(groups[..], [13..=19] | [4, 4, 4, 4] | [4, 4, 4, 4, 3] | [4, 6, 5]);
        if shape && luhn(&digits) {
            out.push_str("•••• ");
            out.extend(digits[digits.len() - 4..].iter().filter_map(|d| char::from_digit(*d, 10)));
        } else {
            out.extend(&chars[start..i]);
        }
    }
    out
}

fn luhn(digits: &[u32]) -> bool {
    let sum: u32 = digits
        .iter()
        .rev()
        .enumerate()
        .map(|(i, d)| if i % 2 == 1 { d * 2 / 10 + d * 2 % 10 } else { *d })
        .sum();
    sum.is_multiple_of(10)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_the_last_digits_of_a_card_go_out() {
        for text in ["4111111111111111", "4111 1111 1111 1111", "4111-1111-1111-1111"] {
            assert_eq!(mask_cards(&format!("pagué con {text}, ok")), "pagué con •••• 1111, ok");
        }
        assert_eq!(mask_cards("3782 822463 10005"), "•••• 0005");
        for same in
            ["gasté 25000 el 2026-12-24", "4111111111111112", "tel 300 123 4567", "ñ 1", "", "1 "]
        {
            assert_eq!(mask_cards(same), same);
        }
    }
}
