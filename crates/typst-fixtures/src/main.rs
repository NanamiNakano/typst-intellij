mod diagnostics;
mod highlights;
mod trees;

use std::fs;
use std::io;
use std::path::{Path, PathBuf};

use clap::Parser;
use typst_syntax::Source;

#[derive(Parser)]
struct Args {
    #[arg(long = "suite", required = true, num_args = 1..)]
    suites: Vec<PathBuf>,
    #[arg(long)]
    output: PathBuf,
}

fn main() -> io::Result<()> {
    let Args { suites, output } = Args::parse();
    for suite in &suites {
        let name = suite.file_name().ok_or_else(|| {
            io::Error::new(io::ErrorKind::InvalidInput, suite.display().to_string())
        })?;
        generate(suite, &output, Path::new(name))?;
    }
    fs::write(output.join("typst-highlights/tags.txt"), highlights::tags())
}

fn generate(input: &Path, output: &Path, prefix: &Path) -> io::Result<()> {
    for entry in fs::read_dir(input)? {
        let entry = entry?;
        let path = prefix.join(entry.file_name());
        let kind = entry.file_type()?;
        if kind.is_dir() {
            generate(&entry.path(), output, &path)?;
        } else if kind.is_file() && entry.file_name() == "LICENSE" {
            let target = output.join("typst").join(&path);
            fs::create_dir_all(target.parent().unwrap())?;
            fs::copy(entry.path(), target)?;
        } else if kind.is_file() && path.extension().is_some_and(|ext| ext == "typ") {
            let source = fs::read_to_string(entry.path())?;
            let cases = output.join("typst").join(path.with_extension(""));
            fs::create_dir_all(&cases)?;
            let fixtures = expectations(&source, &cases)?;
            for (folder, contents) in [
                ("typst-trees", fixtures.trees),
                ("typst-highlights", fixtures.highlights),
                ("typst-diagnostics", fixtures.diagnostics),
            ] {
                let target = output.join(folder).join(&path).with_extension("txt");
                fs::create_dir_all(target.parent().unwrap())?;
                fs::write(target, contents)?;
            }
        }
    }
    Ok(())
}

#[derive(Default)]
struct Fixtures {
    trees: String,
    highlights: String,
    diagnostics: String,
}

fn expectations(source: &str, cases: &Path) -> io::Result<Fixtures> {
    let mut fixtures = Fixtures::default();
    let mut lines = source.lines().peekable();
    while let Some(line) = lines.next() {
        let Some(header) = line.strip_prefix("--- ") else {
            continue;
        };
        let name = header
            .split_whitespace()
            .next()
            .filter(|name| !name.contains(['/', '\\', ':']))
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidData, line))?;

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

        // Both parsers consume the same normalized source, including trailing trivia.
        fs::write(cases.join(format!("{name}.typ")), &body)?;
        let parsed = Source::detached(body);
        trees::append(name, parsed.root(), &mut fixtures.trees);
        highlights::append(name, parsed.root(), &mut fixtures.highlights);
        diagnostics::append(name, &parsed, &mut fixtures.diagnostics);
    }
    Ok(fixtures)
}
