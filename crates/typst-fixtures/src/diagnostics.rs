use std::fmt::Write;

use typst_syntax::{DiagSpan, DiagSpanKind, Source, SyntaxDiagnostic};

pub fn append(name: &str, source: &Source, out: &mut String) {
    out.push_str(name);
    let (errors, warnings) = source.root().errors_and_warnings();
    for diagnostic in errors.iter().chain(&warnings) {
        describe_diagnostic(source, diagnostic, out);
    }
    out.push('\n');
}

fn utf16_range(source: &Source, span: DiagSpan) -> Option<(usize, usize)> {
    let range = match span.get() {
        DiagSpanKind::Number { num, sub_range, .. } => source.range(num, sub_range).unwrap(),
        DiagSpanKind::Range { range, .. } => range,
        DiagSpanKind::Detached => return None,
    };
    let start = source.lines().byte_to_utf16(range.start).unwrap();
    let end = source.lines().byte_to_utf16(range.end).unwrap();
    Some((start, end))
}

fn describe_diagnostic(source: &Source, diagnostic: &SyntaxDiagnostic, out: &mut String) {
    let (start, end) = utf16_range(source, diagnostic.span).expect("missing diagnostic span");
    let severity = if diagnostic.is_error {
        "error"
    } else {
        "warning"
    };
    write!(
        out,
        "\t{severity} {start}..{end} {}",
        escape(&diagnostic.message)
    )
    .unwrap();
    for hint in &diagnostic.hints {
        out.push_str("\thint");
        if let Some((start, end)) = utf16_range(source, hint.span) {
            write!(out, "@{start}..{end}").unwrap();
        }
        write!(out, " {}", escape(&hint.v)).unwrap();
    }
}

// Keep each case on a single line even when a message quotes user input.
fn escape(text: &str) -> String {
    text.replace('\\', "\\\\")
        .replace('\t', "\\t")
        .replace('\r', "\\r")
        .replace('\n', "\\n")
}
