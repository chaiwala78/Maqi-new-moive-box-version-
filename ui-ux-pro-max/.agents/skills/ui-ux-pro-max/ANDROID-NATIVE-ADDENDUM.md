# Android Native UI/UX Addendum

Use this addendum together with `SKILL.md` when designing or improving a native Android application written in Kotlin. The existing skill remains the primary design reference; this file adds Android-specific implementation and review rules.

## 1. Inspect before designing

Before changing UI, inspect the actual project and report:
- Whether screens use Jetpack Compose, XML Views, or a mixture.
- The existing navigation approach, theme system, design tokens, reusable components, image-loading library, and minimum SDK.
- Which screens and flows already exist, and which UI states they support.
- Any existing architecture or conventions that must be preserved.

Do not migrate XML Views to Compose, or Compose to Views, just to make a redesign easier. Do not replace the app architecture or rewrite working screens without a clear requirement.

## 2. Native Android design foundations

- Use `dp` for layout dimensions and spacing; use `sp` for text sizes. Respect system font scaling.
- Use Android system insets and edge-to-edge behavior correctly. Keep content clear of status bars, navigation bars, display cutouts, and gesture areas.
- Use Material 3 principles and components where appropriate, but do not make every app look like an untouched Material template. Branding can be expressed through color, type, shape, imagery, and composition while retaining familiar Android behavior.
- Use a coherent semantic color system: `primary`, `onPrimary`, `secondary`, `surface`, `surfaceVariant`, `background`, `onSurface`, `outline`, `error`, and their dark-theme equivalents. Avoid scattering raw color values across screens.
- Define a spacing scale (for example 4, 8, 12, 16, 24, 32 dp), typography roles, shape tokens, and elevation levels. Reuse them instead of inventing values per screen.
- Use vector assets or a consistent icon library. Do not use emoji as functional icons.
- Respect Android Back behavior, system gestures, keyboard behavior, orientation, and configuration changes.

## 3. Build a real design system, not isolated mockups

Create or reuse shared tokens and components before styling every screen independently:
- Theme colors and typography.
- Page background and content containers.
- Top app bars, bottom navigation, tabs, buttons, chips, cards, dialogs, sheets, text fields, and snackbars.
- Poster/backdrop image treatments and metadata rows when the product is media-focused.
- Loading, empty, error, offline, disabled, selected, and pressed states.

A component should have consistent dimensions, typography, shape, spacing, and interaction behavior wherever it appears. Screen-specific exceptions must be intentional and documented.

## 4. Screen composition and hierarchy

For each screen:
1. Identify the user's primary task.
2. Give the primary content the strongest visual priority.
3. Keep one clear primary action; visually subordinate secondary actions.
4. Group related information and separate unrelated sections with spacing, not excessive borders.
5. Keep labels concise and readable. Avoid tiny metadata, low-contrast text, and unnecessary decorative elements.
6. Use consistent image ratios and reserve image space to prevent layout jumps.
7. Make scrolling behavior obvious. Avoid nested scroll containers unless the interaction genuinely requires them.

For media/catalog screens, prioritize artwork, title, useful metadata, and clear actions. Do not let decorative hero areas, oversized headers, or excessive carousels push the actual content too far down.

## 5. Interaction and accessibility

- Aim for at least 48 × 48 dp touch targets for important interactive controls.
- Provide clear pressed, focused, selected, disabled, and loading states.
- Do not make essential actions available only through long-press, swipe, hover, or hidden gestures.
- Add meaningful `contentDescription` / accessibility semantics to controls and meaningful images; mark decorative imagery appropriately.
- Preserve logical TalkBack traversal and announce state changes where needed.
- Maintain readable contrast in both light and dark themes. Do not communicate status using color alone.
- Support system font scaling without clipping or overlapping content.
- Use confirmation for destructive actions and provide a recovery path for errors.

## 6. Motion and feedback

- Use motion to explain navigation, state changes, and hierarchy, not as decoration.
- Keep most transitions short and interruptible. Avoid blocking taps while animations run.
- Prefer native-feeling transitions and lightweight opacity/translation/scale effects.
- Respect system animation settings and avoid constant shimmer, particle effects, parallax, or autoplay motion that adds noise.
- Give immediate feedback for taps, then show progress for longer operations.

## 7. Performance is part of UI quality

- Keep scrolling smooth on modest Android devices, not only flagship phones.
- Avoid expensive blur, huge shadows, overdraw, large animated backgrounds, and unnecessary recomposition or view invalidation.
- Load images asynchronously, use appropriately sized thumbnails, cache sensibly, and avoid decoding full-resolution artwork into small cards.
- Use lazy/virtualized lists for long catalogs and stable item identity where supported.
- Avoid doing network, database, image processing, or heavy parsing work on the main thread.
- Keep skeletons and placeholders dimensionally stable so content does not jump when loaded.
- Do not add libraries solely for decorative effects.

## 8. Implementation constraints

- Preserve existing navigation, APIs, data models, authentication, playback, caching, and business logic unless the task explicitly asks to change them.
- Keep UI changes scoped. Prefer reusable components and small, reviewable changes over wholesale rewrites.
- Follow the project's existing Kotlin style and architecture.
- If the project uses XML Views, implement with XML and existing View patterns. If it uses Compose, use Compose and the project's existing state conventions. If mixed, follow the conventions of the target screen.
- Do not invent APIs, assets, dependencies, or backend fields. If something is missing, identify it instead of fabricating it.
- After changes, list files changed, behavior preserved, and any assumptions or unresolved issues.

## 9. Required review before calling a screen finished

Check each screen at narrow and wide phone widths and, where relevant, landscape. Review:
- Visual hierarchy and consistency with the design system.
- Text clipping, overflow, contrast, and font scaling.
- Insets, status/navigation bars, keyboard, and bottom navigation overlap.
- Tap target sizes and pressed/disabled/loading states.
- TalkBack labels and traversal order.
- Empty/error/offline/loading states.
- Scroll performance, image loading, and layout stability.
- Back navigation and deep-link entry behavior.

Do not claim the UI is production-ready merely because it compiles. A screen is complete only after its visual and interaction states have been reviewed.

## 10. Output expected from an AI coding agent

For a UI task, provide:
1. A brief description of the current UI and its problems.
2. The proposed visual direction and reusable design tokens.
3. The implementation plan, identifying screens/components affected.
4. The actual code changes.
5. A concise verification report: what was checked, what could not be checked, and any remaining issues.

Do not stop after producing a design description when the task asks for implementation. Do not silently redesign unrelated screens.
