--- hint-after-missing-identifier ---
#set ()

--- hint-after-lexer-error ---
#{ x@<label> }

--- rejected-raw-without-warning ---
#import "a": ```lang```

--- raw-tag-utf16-offsets ---
🚀```C++🌍 test```

--- emphasis-without-closing-delimiter ---
*x

--- duplicate-key-after-decoding ---
#(a: 1, "\u{61}": 2)

--- for-missing-pattern-and-comma ---
#for , in items [item]
