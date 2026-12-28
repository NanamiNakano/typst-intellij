package dev.thynanami.idea.typst.highlighting

import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import dev.thynanami.idea.typst.TypstFileType
import com.intellij.openapi.options.colors.ColorSettingsPage as PlatformColorSettingsPage

class ColorSettingsPage : PlatformColorSettingsPage {
    override fun getDisplayName() = TypstFileType.name
    override fun getIcon() = TypstFileType.icon
    override fun getHighlighter() = SyntaxHighlighter()

    override fun getAttributeDescriptors() = Tag.entries.map { tag ->
        AttributesDescriptor({ tag.displayName }, tag.key)
    }.toTypedArray()

    override fun getColorDescriptors() = ColorDescriptor.EMPTY_ARRAY

    override fun getAdditionalHighlightingTagToDescriptorMap() = Tag.entries.associate { it.name to it.key }

    override fun getDemoText() = $$"""
        // Fixing syntax errors with special relativity.
        /* Block comments span lines
           /* and nest. */ */
        <Keyword>#</Keyword>import calc<Punctuation>:</Punctuation> pow<Punctuation>,</Punctuation> round

        <Keyword>#</Keyword>let red = 650nm // Oops! Typst has no nanometers.
        <Keyword>#</Keyword>let skull = "\u{2620}"

        <Keyword>#</Keyword>set <Function>par</Function><Punctuation>(</Punctuation>justify<Punctuation>:</Punctuation> true<Punctuation>)</Punctuation>
        <Keyword>#</Keyword>set math<Punctuation>.</Punctuation><Function>equation</Function><Punctuation>(</Punctuation>numbering<Punctuation>:</Punctuation> "(1)"<Punctuation>)</Punctuation>
        <Keyword>#</Keyword>show <Function>heading</Function><Punctuation>:</Punctuation> it => <Function>text</Function><Punctuation>(</Punctuation><Function>rgb</Function><Punctuation>(</Punctuation>"#c0392b"<Punctuation>),</Punctuation> 1.2em<Punctuation>,</Punctuation> it<Punctuation>.</Punctuation>body<Punctuation>)</Punctuation>

        <Heading>= Can You Outrun a Syntax Error?</Heading> <question>

        Errors are <Strong>*red*</Strong>, success is <Emph>_green_</Emph>. At high speed, the Doppler effect
        turns one into the other. <Strong>*<Emph>_Do not try this at work._</Emph>*</Strong> \
        See <Ref>@doppler</Ref>, or https://en.wikipedia.org/wiki/Doppler_effect for sirens.

        <ListMarker>/</ListMarker> <ListTerm>Scrolling</ListTerm><Punctuation>:</Punctuation> Sideways motion only makes red redder. At half the speed of
          light, the error turns infrared---invisible, but still there...
        <ListMarker>/</ListMarker> <ListTerm>Charging</ListTerm><Punctuation>:</Punctuation> Run at the screen instead. Cost: \$0, plus one laptop.

        $ <Interpolated>lambda</Interpolated>' <MathOperator>/</MathOperator> <Interpolated>lambda</Interpolated> &= √<MathGroupingParens>((</MathGroupingParens>1 - <Interpolated>beta</Interpolated><MathGroupingParens>)</MathGroupingParens> <MathOperator>/</MathOperator> <MathGroupingParens>(</MathGroupingParens>1 + <Interpolated>beta</Interpolated><MathGroupingParens>))</MathGroupingParens>, <Interpolated>quad</Interpolated> <Interpolated>beta</Interpolated> = v <MathOperator>/</MathOperator> c < 1 \
          E<MathOperator>_</MathOperator><Interpolated>#skull</Interpolated> &= <MathGroupingParens>(</MathGroupingParens><Interpolated>gamma</Interpolated> - 1<MathGroupingParens>)</MathGroupingParens> m c^2 <Escape>-></Escape> <Interpolated>infinity</Interpolated> "as" <Interpolated>beta</Interpolated> <Escape>-></Escape> 1 $ <doppler>

        /// Head-on speed that repaints one color as another.
        /// -> float | none
        <Keyword>#</Keyword>let <Function>speed</Function><Punctuation>(</Punctuation>from<Punctuation>,</Punctuation> to<Punctuation>,</Punctuation> digits<Punctuation>:</Punctuation> 2<Punctuation>)</Punctuation> = <Punctuation>{</Punctuation>
          if to >= from <Punctuation>{</Punctuation> return none <Punctuation>}</Punctuation>
          let ratio = <Function>pow</Function><Punctuation>(</Punctuation>from <Operator>/</Operator> to<Punctuation>,</Punctuation> 2<Punctuation>)</Punctuation>
          <Function>round</Function><Punctuation>((</Punctuation>ratio - 1<Punctuation>)</Punctuation> <Operator>/</Operator> <Punctuation>(</Punctuation>ratio + 1<Punctuation>),</Punctuation> digits<Punctuation>:</Punctuation> digits<Punctuation>)</Punctuation>
        <Punctuation>}</Punctuation>

        <Keyword>#</Keyword>for <Punctuation>(</Punctuation>color<Punctuation>,</Punctuation> nm<Punctuation>)</Punctuation> in <Punctuation>(</Punctuation>yellow<Punctuation>:</Punctuation> 575<Punctuation>,</Punctuation> green<Punctuation>:</Punctuation> 530<Punctuation>,</Punctuation> blue<Punctuation>:</Punctuation> 470<Punctuation>)</Punctuation> <Punctuation>[</Punctuation>
          <ListMarker>+</ListMarker> To see <Interpolated>#color</Interpolated>, charge at <Function>#speed</Function><Punctuation>(</Punctuation>red<Punctuation>,</Punctuation> nm<Punctuation>)</Punctuation>$c$.
        <Punctuation>]</Punctuation>

        At $0.2c$, a 1.5~kg laptop lands like 0.7~megatons of TNT. Or just:

        <Raw>```diff
        - #let red = 650nm
        + #let red = 650
        ```</Raw>
    """.trimIndent()
}
