use std::fmt::Write;

pub(crate) fn string(out: &mut String, text: &str) {
    out.push('"');
    for character in text.chars() {
        match character {
            '"' => out.push_str(r#"\""#),
            '\\' => out.push_str(r"\\"),
            '\n' => out.push_str(r"\n"),
            '\r' => out.push_str(r"\r"),
            '\t' => out.push_str(r"\t"),
            '\u{08}' => out.push_str(r"\b"),
            '\u{0c}' => out.push_str(r"\f"),
            '\0'..='\u{1f}' => {
                let _ = write!(out, "\\u{:04x}", u32::from(character));
            }
            _ => out.push(character),
        }
    }
    out.push('"');
}

#[cfg(test)]
mod tests {
    #[test]
    fn escapes_rfc8259_string_characters() {
        let mut encoded = String::new();
        super::string(&mut encoded, "\"\\\0\u{07}\u{08}\t\n\u{0b}\u{0c}\r\u{1f}é");
        assert_eq!(encoded, r#""\"\\\u0000\u0007\b\t\n\u000b\f\r\u001fé""#);
    }
}
