use std::fmt::Write;

use typst_syntax::SyntaxNode;

pub fn append(name: &str, root: &SyntaxNode, out: &mut String) {
    write!(out, "{name} ").unwrap();
    describe(root, out);
    out.push('\n');
}

// Match IntelliJ's UTF-16 offsets and omission of zero-width nodes.
fn describe(node: &SyntaxNode, out: &mut String) {
    if node.is_empty() {
        return;
    }
    write!(out, "{:?}", node.kind()).unwrap();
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
