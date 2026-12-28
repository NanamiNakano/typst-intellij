--- missing-operand-before-comment ---
#let x = 1 + /* comment */ * 2

--- delimiter-before-next-heading ---
📝 #f(1;
= Next

--- closure-after-dictionary-backtrack ---
#let f = (x: 1, x: 2) => x

--- rejected-pattern-with-nested-error ---
#let (f(1, 1: 2), y) = pair

--- import-recover-before-rename ---
#import "a": =>: as }a]

--- import-after-erroneous-separator ---
#import "a": if 0b3"h"

--- lexical-error-instead-of-equals ---
#let ()!@; alpha

--- lexical-error-instead-of-in ---
#let x = y not !; alpha

--- atomic-context-end-of-input ---
#context /* comment */

--- math-argument-end-of-input ---
#[ $ foo.bar(a:

--- unclosed-content-in-pattern ---
#let (a, [b: (c, d), ..rest) = x
