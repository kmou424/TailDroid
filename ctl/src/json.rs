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

pub(crate) enum Value<'a> {
    String(String),
    Bool(bool),
    Number(&'a str),
    Other,
}

pub(crate) fn read_object(
    text: &str,
    mut field: impl FnMut(&str, Value<'_>) -> Option<()>,
) -> Option<()> {
    let mut parser = Parser(text);
    parser.object(0, &mut field)?;
    parser.trim().is_empty().then_some(())
}

struct Parser<'a>(&'a str);

impl<'a> Parser<'a> {
    fn trim(&mut self) -> &'a str {
        self.0 = self.0.trim_start_matches([' ', '\n', '\r', '\t']);
        self.0
    }

    fn eat(&mut self, token: &str) -> bool {
        if let Some(rest) = self.trim().strip_prefix(token) {
            self.0 = rest;
            true
        } else {
            false
        }
    }

    fn expect(&mut self, token: &str) -> Option<()> {
        self.eat(token).then_some(())
    }

    fn object(
        &mut self,
        depth: usize,
        field: &mut impl FnMut(&str, Value<'a>) -> Option<()>,
    ) -> Option<()> {
        self.expect("{")?;
        if !self.eat("}") {
            loop {
                let key = self.read_string()?;
                self.expect(":")?;
                field(&key, self.value(depth + 1)?)?;
                if self.eat("}") {
                    break;
                }
                self.expect(",")?;
            }
        }
        Some(())
    }

    fn value(&mut self, depth: usize) -> Option<Value<'a>> {
        if depth > 32 {
            return None;
        }
        Some(match self.trim().as_bytes().first()? {
            b'"' => Value::String(self.read_string()?),
            b't' => self.expect("true").map(|()| Value::Bool(true))?,
            b'f' => self.expect("false").map(|()| Value::Bool(false))?,
            b'n' => self.expect("null").map(|()| Value::Other)?,
            b'{' => {
                self.object(depth, &mut |_, _| Some(()))?;
                Value::Other
            }
            b'[' => {
                self.expect("[")?;
                if !self.eat("]") {
                    loop {
                        self.value(depth + 1)?;
                        if self.eat("]") {
                            break;
                        }
                        self.expect(",")?;
                    }
                }
                Value::Other
            }
            b'-' | b'0'..=b'9' => Value::Number(self.number()?),
            _ => return None,
        })
    }

    fn number(&mut self) -> Option<&'a str> {
        fn digits(text: &str) -> Option<&str> {
            let rest = text.trim_start_matches(|c: char| c.is_ascii_digit());
            (rest.len() < text.len()).then_some(rest)
        }

        let input = self.0;
        let rest = input.strip_prefix('-').unwrap_or(input);
        let mut rest = match rest.strip_prefix('0') {
            Some(rest) => rest,
            None => digits(rest)?,
        };
        if let Some(fraction) = rest.strip_prefix('.') {
            rest = digits(fraction)?;
        }
        if let Some(exp) = rest.strip_prefix(['e', 'E']) {
            rest = digits(exp.strip_prefix(['+', '-']).unwrap_or(exp))?;
        }
        self.0 = rest;
        Some(&input[..input.len() - rest.len()])
    }

    fn read_string(&mut self) -> Option<String> {
        self.expect("\"")?;
        let mut out = String::new();
        loop {
            let character = self.next_char()?;
            out.push(match character {
                '"' => return Some(out),
                '\\' => match self.next_char()? {
                    c @ ('"' | '\\' | '/') => c,
                    'b' => '\u{08}',
                    'f' => '\u{0c}',
                    'n' => '\n',
                    'r' => '\r',
                    't' => '\t',
                    'u' => self.unicode_escape()?,
                    _ => return None,
                },
                '\0'..='\u{1f}' => return None,
                c => c,
            });
        }
    }

    fn next_char(&mut self) -> Option<char> {
        let mut chars = self.0.chars();
        let character = chars.next()?;
        self.0 = chars.as_str();
        Some(character)
    }

    fn hex_quad(&mut self) -> Option<u32> {
        let mut value = 0;
        for _ in 0..4 {
            value = value * 16 + self.next_char()?.to_digit(16)?;
        }
        Some(value)
    }

    fn unicode_escape(&mut self) -> Option<char> {
        let mut codepoint = self.hex_quad()?;
        if (0xd800..=0xdbff).contains(&codepoint) {
            self.0 = self.0.strip_prefix("\\u")?;
            let low = self.hex_quad()?;
            if !(0xdc00..=0xdfff).contains(&low) {
                return None;
            }
            codepoint = 0x10000 + ((codepoint - 0xd800) << 10) + (low - 0xdc00);
        }
        char::from_u32(codepoint)
    }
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
