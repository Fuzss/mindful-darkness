# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [v26.4.1-mc26.4.x] - 2026-12-20

### Changed

- Update to Minecraft 26.4.1
- Bring back instant dark mode switching without reloading resource packs
- Replace the darkening algorithms with the new saturation-based "Saturation Adaptive" and "Saturation Weighted"
  algorithms
- Rework font brightening to use an HSV brightness floor that preserves hue and saturation, including on styled text
- Rework & categorize some config options to make them easier to work with

### Fixed

- Respect widget alpha when rendering the dark mode switcher button (only affects the title screen)
- Apply font brightening to text prepared after screen extraction, such as recipe book search boxes

## [v26.4.0-mc26.4.x] - 2026-12-18

### Changed

- Update to Minecraft 26.4.x
