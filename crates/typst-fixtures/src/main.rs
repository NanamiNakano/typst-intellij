use std::env;
use std::fmt::Write;
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

use typst_syntax::{SyntaxKind, SyntaxNode, parse};

fn main() -> io::Result<()> {
    let args: Vec<_> = env::args_os().skip(1).map(PathBuf::from).collect();
    let [input, output] = args.as_slice() else {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "usage: typst-fixtures <input-dir> <output-dir>",
        ));
    };
    generate(input, output)
}

fn generate(input: &Path, output: &Path) -> io::Result<()> {
    fs::create_dir_all(output)?;
    for entry in fs::read_dir(input)? {
        let entry = entry?;
        let target = output.join(entry.file_name());
        let kind = entry.file_type()?;
        if kind.is_dir() {
            generate(&entry.path(), &target)?;
        } else if kind.is_file() && entry.path().extension().is_some_and(|ext| ext == "typ") {
            let source = fs::read_to_string(entry.path())?;
            fs::write(target.with_extension("txt"), expectations(&source)?)?;
        }
    }
    Ok(())
}

fn expectations(source: &str) -> io::Result<String> {
    let mut out = String::new();
    let mut lines = source.lines().peekable();
    while let Some(line) = lines.next() {
        let Some(header) = line.strip_prefix("--- ") else {
            continue;
        };
        let name = header.split_whitespace().next().ok_or_else(|| {
            io::Error::new(io::ErrorKind::InvalidData, "missing Typst test case name")
        })?;

        // Strip upstream diagnostic annotations while preserving blank lines and comments.
        let mut body = String::new();
        while let Some(line) = lines.next_if(|line| !line.starts_with("--- ")) {
            let trimmed = line.trim_start_matches(' ');
            if !["// Error:", "// Warning:", "// Hint:"]
                .iter()
                .any(|prefix| trimmed.starts_with(prefix))
            {
                body.push_str(line);
                body.push('\n');
            }
        }

        let parsed = parse(&body);
        write!(out, "{name} ").unwrap();
        if parsed.errors_and_warnings().0.is_empty() {
            describe(&parsed, &mut out);
        } else {
            out.push_str("Error");
        }
        out.push('\n');
    }
    Ok(out)
}

// Match IntelliJ's whitespace tokens, UTF-16 offsets and omission of zero-width nodes.
fn describe(node: &SyntaxNode, out: &mut String) {
    if node.is_empty() {
        return;
    }
    match node.kind() {
        SyntaxKind::Space | SyntaxKind::Parbreak => out.push_str("WHITE_SPACE"),
        kind => write!(out, "{kind:?}").unwrap(),
    }
    if node.children().len() == 0 {
        write!(out, ":{}", node.leaf_text().encode_utf16().count()).unwrap();
    } else {
        out.push('(');
        for (i, child) in node
            .children()
            .filter(|child| !child.is_empty())
            .enumerate()
        {
            if i > 0 {
                out.push(' ');
            }
            describe(child, out);
        }
        out.push(')');
    }
}
