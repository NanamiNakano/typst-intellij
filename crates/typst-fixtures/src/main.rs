use std::env;
use std::fmt::Write;
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

use typst_syntax::{LinkedNode, SyntaxKind, SyntaxNode, Tag, highlight, parse};

fn main() -> io::Result<()> {
    let args: Vec<_> = env::args_os().skip(1).map(PathBuf::from).collect();
    let [input, output] = args.as_slice() else {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "usage: typst-fixtures <input-dir> <output-dir>",
        ));
    };
    let highlights = output.join("typst-highlights");
    generate(input, &output.join("typst-trees"), &highlights)?;
    let mut tags = String::new();
    for tag in Tag::LIST {
        writeln!(tags, "{tag:?}").unwrap();
    }
    fs::write(highlights.join("tags.txt"), tags)
}

fn generate(input: &Path, trees: &Path, highlights: &Path) -> io::Result<()> {
    fs::create_dir_all(trees)?;
    fs::create_dir_all(highlights)?;
    for entry in fs::read_dir(input)? {
        let entry = entry?;
        let tree = trees.join(entry.file_name());
        let tags = highlights.join(entry.file_name());
        let kind = entry.file_type()?;
        if kind.is_dir() {
            generate(&entry.path(), &tree, &tags)?;
        } else if kind.is_file() && entry.path().extension().is_some_and(|ext| ext == "typ") {
            let source = fs::read_to_string(entry.path())?;
            let (structure, ranges) = expectations(&source)?;
            fs::write(tree.with_extension("txt"), structure)?;
            fs::write(tags.with_extension("txt"), ranges)?;
        }
    }
    Ok(())
}

fn expectations(source: &str) -> io::Result<(String, String)> {
    let mut trees = String::new();
    let mut ranges = String::new();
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
        write!(trees, "{name} ").unwrap();
        ranges.push_str(name);
        if parsed.errors_and_warnings().0.is_empty() {
            describe(&parsed, &mut trees);
            highlights(&LinkedNode::new(&parsed), &mut ranges, &mut 0);
        } else {
            trees.push_str("Error");
            ranges.push_str(" Skip");
        }
        trees.push('\n');
        ranges.push('\n');
    }
    Ok((trees, ranges))
}

fn highlights(node: &LinkedNode, out: &mut String, offset: &mut usize) {
    let start = *offset;
    *offset += node.leaf_text().encode_utf16().count();
    for child in node.children() {
        highlights(&child, out, offset);
    }
    if start != *offset
        && let Some(tag) = highlight(node)
    {
        write!(out, " {start}..{offset}={tag:?}").unwrap();
    }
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
