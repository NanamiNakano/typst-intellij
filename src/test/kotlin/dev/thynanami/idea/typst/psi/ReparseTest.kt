package dev.thynanami.idea.typst.psi

import dev.thynanami.idea.typst.ParsingTestCase

// Before/after pairs from typst-syntax 0.15.1, src/reparser.rs.
class ReparseTest : ParsingTestCase() {
    fun testBasic() {
        doReparseTest("some content", "do it")
        doReparseTest("some content", "")
        doReparseTest("", "do it")
        doReparseTest("some content", "some content do it")
    }

    fun testMarkup() {
        doReparseTest("abc~def~gh~", "abc~d+f~gh~")
        doReparseTest("~~~~~~~", "~~~A~~~")
        doReparseTest("abc~~", "ac~~")
        doReparseTest("~b~c~d~e", "a~b~c~d~e")
        doReparseTest("a~b~c~d~", "a~b~c~d~e")
        doReparseTest("\nb\nc\nd\ne", "a\nb\nc\nd\ne")
        doReparseTest("a\nb\nc\nd\n", "a\nb\nc\nd\ne")
        doReparseTest("#var;hello", "#var;hella")
        doReparseTest("https:/world", "https://world")
        doReparseTest("hello  world", "hello  walkers")
        doReparseTest("a d e", "a b c d e")
        doReparseTest("~*~*~", "~**~*~")
        doReparseTest("::1\n2. a\n3", "::1\n2. 4a\n3")
        doReparseTest("* #{1+2} *", "* #{1+3} *")
        doReparseTest("#{(0, 1, 2)}", "#{(0, 11pt, 2)}")
        doReparseTest("\n= A heading", "\n= An evocative heading")
        doReparseTest("#call() abc~d", "#call()[] abc~d")
        doReparseTest("a your thing a", "a yourathing a")
        doReparseTest("#grid(columns: (auto, 1fr, 40%))", "#grid(columns: (4pt, 1fr, 40%))")
        doReparseTest("abc\n= a head\njoke", "abc\nmore\n\n= a head\njoke")
        doReparseTest("#show f: a => b..", "#show f: a => b..c")
        doReparseTest("#for", "#for//")
        doReparseTest("a\n#let \nb", "a\n#let i\nb")
        doReparseTest("#{{let x = z}; a = 1} b", "#{{let //x = z}; a = 1} b")
        doReparseTest("a ```typst hello```", "a ```typst hello``")
        doReparseTest("a{b}c", "a#{b}c")
        doReparseTest("a#{b}c", "a{b}c")
    }

    fun testErrorRecovery() {
        doReparseTest("#let (a, a) = pair", "#let (a, b) = pair")
        doReparseTest("#show heading", "#show: heading")
        doReparseTest("#let x = (a: 1, a: 2)", "#let x = (a: 1, a: 2) => a")
        doReparseTest("#[x *unfinished]\n= Title", "#[x *finished*]\n= Title")
        doReparseTest("\$frac(a, b\$", "\$frac(a, b)\$")
        doReparseTest("#let x = 1 + /* note */ * 2", "#let x = 1 + /* note */ 2")
    }

    fun testBlock() {
        doReparseTest("Hello #{ x + 1 }!", "Hello #{ abc + 1 }!")
        doReparseTest("A#{}!", "A#{\"}!")
        doReparseTest("#{ [= x] }!", "#{ [== x] }!")
        doReparseTest("#[[]]", "#[[\\]]")
        doReparseTest("#[[ab]]", "#[[a\\]]")
        doReparseTest("#{}}", "#{{}}")
        doReparseTest("A: #[BC]", "A: #[B{C]")
        doReparseTest("A: #[BC]", "A: #[B#{C]")
        doReparseTest("A: #[BC]", "A: #[B#{}C]")
        doReparseTest("#{\"ab\"}A", "#{\"abc\"}A")
        doReparseTest("#{\"ab\"}A", "#{\"abc}A")
        doReparseTest("a#[]b", "a#[#{]b")
        doReparseTest("a#{call(); abc}b", "a#{call([]); abc}b")
        doReparseTest("a #while x {\n g(x) \n}  b", "a #while x {//\n g(x) \n}  b")
        doReparseTest("a#[]b", "a#[[hey]]b")
    }

    fun testContextOutsideFragment() {
        doReparseTest("prefix #[ - a\n   b]", "prefix #[ - x\n   b]")
        doReparseTest("#{} #[ - abc\n        body]", "#{long} #[ - abc\n        body]")
        doReparseTest("a `b``c` d", "a ```c` d")
        doReparseTest("a#{1}b", "a#{" + "- ".repeat(MAX_DEPTH - 2) + "1}b")
    }

    private fun checkUnclosedString(before: String, after: String) {
        val start = before.indexOf('"')
        val token = parse("unclosed", before).findElementAt(start)!!
        assertEquals(before, SyntaxKind.ERROR, token.node.elementType)
        assertEquals(before.substring(start), token.text)
        doReparseTest(before, after)
    }

    fun testUnclosedEmbedded() {
        checkUnclosedString("#\"a\nb\nc", "#\"a\nb\nc\"")
        checkUnclosedString("#return \"a\nb\nc", "#return \"a\nb\nc\"")
        checkUnclosedString("#import \"@preview/pkg", "#import \"@preview/pkg\"")
        doReparseTest("#import [a\nb\nc", "#import [a\nb\nc]")
        doReparseTest($$"#import $a\nb\nc", $$"#import $a\nb\nc$")
        checkUnclosedString("#set thing\"a\n", "#set thing\"a\n\"")
        checkUnclosedString("#let x = \"a\nb\nc", "#let x = \"a\nb\nc\"")
        checkUnclosedString("#let x = {\"a\nb\nc}", "#let x = {\"a\nb\nc\"}")
        checkUnclosedString("#if x {\"a\nb\nc", "#if x {\"a\nb\nc\"")
        checkUnclosedString("#if x \"a\nb\nc", "#if x \"a\nb\nc\"")
        checkUnclosedString("#if x \"a\nb\nc", "#if x {}\"a\nb\nc")
        doReparseTest($$"#if x $a\nb\nc", $$"#if x $a\nb\nc$")
        checkUnclosedString("#for x in \"a\nb\nc", "#for x in \"a\nb\nc\"")
        checkUnclosedString("#for x \"a\nb\nc", "#for x in \"a\nb\nc")
    }
}
