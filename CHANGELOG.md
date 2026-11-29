## [Unreleased]

## [0.1.6]

- Fix tinymist crashing on files outside the local file system
- Fix preview not recovering after restarting tinymist from the status bar
- Fixed plugin lifecycle

## [0.1.5]

- Update IntelliJ platform to 2026.3
- Update bundled tinymist to 0.15.12

## [0.1.4]

Bug fixes

## [0.1.3]

Bug fixes

## [0.1.2]

- Add support of commenter
- Add support of refactor

## [0.1.1]

- Fix unexpected navigation in preview panel
- Add support of project root in run configurations
- Add support of tinymist status indicator
- Add support of scroll sync

## [0.1.0]

All major feature is implemented.

- Usage and declaration support
- Fix continuation

## [0.0.10]

- Continuation on list and closing
- Code style settings

## [0.0.9]

- Add supports of [typm](https://github.com/NanamiNakano/typm)

## [0.0.8]

- Fix math completion responsive issue by loading symbol previews in the background.
- `tinymist` is now bundled in plugin.
- Add TextMate grammar.
- Add support of semantic highlighting
- Enable IntelliJ spell checking

## [0.0.7]

- Upgrade to `tinymist` `v0.15.8`.
- Fix preview lagging issue, if still laggy add `-Djcef.remote.enabled=false` to custom VM options.
- Fix preview does not show caret when jumping back to source.
