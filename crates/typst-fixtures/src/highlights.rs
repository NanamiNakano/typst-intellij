use std::fmt::Write;

use typst_syntax::{LinkedNode, SyntaxNode, Tag, highlight};

pub fn tags() -> String {
    let mut tags = String::new();
    for tag in Tag::LIST {
        writeln!(tags, "{tag:?}").unwrap();
    }
    tags
}

pub fn append(name: &str, root: &SyntaxNode, out: &mut String) {
    out.push_str(name);
    if root.diagnosis().errors {
        out.push_str(" Skip");
    } else {
        highlights(&LinkedNode::new(root), out, &mut 0);
    }
    out.push('\n');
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
