# Instructions for Google AI Studio

Read these files before making UI changes:
1. `.agents/skills/ui-ux-pro-max/SKILL.md`
2. `.agents/skills/ui-ux-pro-max/ANDROID-NATIVE-ADDENDUM.md`

Treat them as design and quality guidance, not permission to rewrite the whole app.

## Project-first rules

- Inspect the complete project before proposing changes.
- Confirm whether the target screen uses Kotlin + Jetpack Compose, Kotlin + XML Views, or another existing approach. Follow what the project actually uses.
- Do not convert the app's UI framework or architecture just for convenience.
- Identify existing design tokens, reusable components, navigation, and theme handling before adding new ones.
- Preserve existing features, data flow, APIs, backend behavior, playback, authentication, and caching.
- Do not invent assets, API fields, or dependencies. Ask for missing inputs only when they block implementation.

## UI quality target

Create a distinctive, cohesive, polished Android interface. Avoid generic template layouts, random gradients, excessive glass effects, emoji icons, tiny low-contrast text, decorative clutter, and animations that harm performance.

Use a consistent design system for color, typography, spacing, shapes, icons, elevation, and interaction states. Design the full screen states, not just the happy-path screenshot: loading, empty, error, offline, selected, pressed, disabled, and success where relevant.

Prioritize clear hierarchy, readable content, predictable navigation, accessible touch targets, TalkBack semantics, system insets, and smooth scrolling on mid-range devices.

## Work process

1. Audit the current project and target screens.
2. Summarize the existing UI problems and constraints.
3. Propose a compact visual direction and design tokens.
4. Implement in small, scoped changes using the existing Kotlin UI stack.
5. Review all affected screens and states for consistency, accessibility, and performance.
6. Report changed files, preserved behavior, checks performed, and anything not verified.

Do not claim testing that was not actually performed. Do not modify unrelated screens or backend logic.
