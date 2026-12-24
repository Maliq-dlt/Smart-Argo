# Acknowledgments

## Development assistance

### Gemini (Google Antigravity)

Gemini, working in Google Antigravity, added:

- **Android, Apple-style screens (17 Nov 2026).** The rest of the A4 screens and flows: species catalog, learning mode and check-in, unit and device workflows, idempotent requests, and QR for two-step sign-in.
- **Garden concept in Compose (19 Nov 2026).** Adaptive launcher icon, welcome sky in four times of day, Liquid Glass logo reveal (AGSL on Android 13+), the stacked plant cards, the mascot's six moods and the peak chart with touch scrubbing.
- **Bug sweep and Tane rebrand of the docs (6 Dec 2026).** Nagi looks before walking home, plant interest for Nagi, layout fixes on Detail and in practice mode, documents renamed to Tane.
- **Loading, login and Tane web rebrand, [534a86a](https://github.com/Maliq-dlt/Smart-Argo/commit/534a86a) (7 Dec 2026).** Launch and login animations with five Nagi and Ritsu playsets, no flash between dark and light, lighter Three.js device model (first open about 1.4 s down to 0.28 s), the new Ruang tanam and the full Tane name and logo on the web.
- **Security hardening, [d152801](https://github.com/Maliq-dlt/Smart-Argo/commit/d152801) (8 Dec 2026).** Weather rate limit in Postgres, stricter 2FA step-up, RLS and index fixes, harder Edge Functions, and opt-in Cloudflare Turnstile on web and Android.
- **iOS 1:1 with Android (9 Dec 2026).** Grew Codex's iOS foundation into full SwiftUI screens: plant stage renders, introduction, garden views, highlights in Activity, care notifications, Dynamic Island and the home widget.

### OpenAI Codex

[OpenAI Codex](https://openai.com/codex/) assisted with the Supabase production-origin configuration, Cloudflare Pages deployment workflow, release checks, and deployment documentation in [commit d059896](https://github.com/Maliq-dlt/Smart-Argo/commit/d059896f27ec989678af479a40d78d1f76d32aa2). In Android part 43 (2026-12-21) it built the Baseline Profile module, predictive back, the haptic map, pull to refresh, the water ruler, mascot reactions, empty and error states, recorded interface sounds, the care streak with its celebration and the monthly recap, from briefs written and checked by Claude.

The landing scenes in `public/beranda/` are modelled and rendered for Tane in Blender and drawn with [three.js](https://threejs.org/) 0.187.0 (MIT). Typography: [Geist](https://vercel.com/font) by Vercel under the SIL Open Font License 1.1 (`OFL-geist.txt`, in `public/fonts/` and `android/licenses/`; replaces Fraunces Soft and General Sans since 2026-12-21). Smooth scrolling on the landing uses [Lenis](https://github.com/darkroomengineering/lenis) 1.3.27 (MIT). Icons: [Phosphor Icons](https://phosphoricons.com/) via `@phosphor-icons/react` 2.1.10 (MIT).

## Dashboard (2026-11-12)

Composition after the Dribbble shot "Smart Plant Monitoring Dashboard" by [Oripio](https://dribbble.com/shots/26065126) (plant at the centre with leader lines to readings, a round lens, a column of three cards). Only the composition is taken; no artwork, text, or asset is copied. Patterns from 21st.dev, adapted without copying code: rail-panel-sidebar by dhxwhy (rail with sliding active marker), r-select by edwinvakayil (animated Radix select), waveform-player by ruixen.ui (sample bars on the session clock).

## QR and record proof (2026-11-13)

QR reading uses [barcode-detector](https://github.com/Sec-ant/barcode-detector) 3.2.3 and [zxing-wasm](https://github.com/Sec-ant/zxing-wasm) (MIT, ZXing-C++ under Apache-2.0); the reader WASM is bundled with the site. QR generation uses [uqr](https://github.com/unjs/uqr) 0.1.3 (MIT). Wallet discovery follows EIP-6963 and EIP-1193; no wallet SDK is bundled.

## Landing 2D and 3D (2026-11-13)

The landing page of 2026-11-13 (device model, posters and growth animation) was removed on 2026-12-24. Its sources and credits stay in the Git history (`public/landing/CREDITS.md`).

The notes below preserve attribution for earlier component adaptations and retired landing assets. The former flower carousel and its botanical 3D assets are no longer shipped.

# Botanical assets

## Loading-screen seedling (2026-12-22)

Modelled and rendered for Tane in Blender by `scripts/boot-sprout.py`. No third-party models, textures or images.

## Android plant renders (2026-12-06)

The eight stylized 3D plant renders in `android/app/src/main/res/drawable-nodpi/render_*.webp` (chili: seedling, leafy, flowering, fruiting; shallot: sprout, leafy, bulbing, ripening) were generated with OpenAI GPT Image from text prompts written for Tane (no reference images, no third-party artwork; the soft product-render look takes only the idea of Joe Mortell's Dribbble shot "Which size vase do you need?", nothing from it). They were scaled to one pot width, the pot part (below the rim) stretched to one height so every stage shares the same pot, placed on a shared baseline, kept with transparency and exported as WebP. Regenerated the same day with a stricter illustration prompt (few large smooth leaves, no texture), after the first set still read as photographs; replaces both earlier sets.

Models and texture maps: [Poly Haven](https://polyhaven.com), [CC0](https://polyhaven.com/license). Rendered posters and thumbnails derive from these models. Assets reduced to one specimen and embedded WebP textures for this website.

- [Planter Pot Clay](https://polyhaven.com/a/planter_pot_clay)
- [Flower Gazania](https://polyhaven.com/a/flower_gazania)
- [Flower Ursinia](https://polyhaven.com/a/flower_ursinia)
- [Flower Heliophila](https://polyhaven.com/a/flower_heliophila)
- [Periwinkle Plant](https://polyhaven.com/a/periwinkle_plant)
- [Flower Empodium](https://polyhaven.com/a/flower_empodium)
- [Rock Moss Set 01](https://polyhaven.com/a/rock_moss_set_01)

## Android badges, empty states and sounds (2026-12-21)

The six illustrations in `android/app/src/main/res/drawable-nodpi/art_*.webp` (care-streak badges for 3, 7 and 30 days; no pot yet; offline; something went wrong) were generated with OpenAI GPT Image from text prompts written for Tane, in the same soft-render style as the plant renders (no reference images, no third-party artwork), then cut out to transparency and exported as WebP.

The interface sounds in `android/app/src/main/res/raw/sfx_*.ogg` were replaced on 2026-12-24. They are recordings from [Freesound](https://freesound.org), found through [Openverse](https://openverse.org). They were trimmed, faded, filtered, levelled and converted to mono OGG; some were also changed in pitch, and the chimes combine several kalimba notes.

- `sfx_press`: ["Wood Knock Clean Close.wav"](https://freesound.org/people/Geoff-Bremner-Audio/sounds/670316) by Geoff-Bremner-Audio, [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)
- `sfx_step`: ["cup_02.wav"](https://freesound.org/people/Nightflame/sounds/368613) by Nightflame, [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)
- `sfx_open`, `sfx_close`: ["Single Water Drop"](https://freesound.org/people/paespedro/sounds/174718) by paespedro, [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)
- `sfx_pull`: ["tapping amphora-10.wav"](https://freesound.org/people/Thalamus_Lab/sounds/205071) by Thalamus_Lab, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)
- `sfx_ripple`: ["water drop 1.aif"](https://freesound.org/people/beskhu/sounds/273870) by beskhu, [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)
- `sfx_watered`: ["Watering the plant with cup 01"](https://freesound.org/people/CaKon/sounds/522152) by CaKon, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- `sfx_rain`: "Rain, on leaves, close up, popping, brittle, NOTL, 2011.wav" by TRP, CC0 1.0
- `sfx_thunder`: "Distant Thunder 3" by Fission9, CC0 1.0
- `sfx_pour`, `sfx_pour_short`: ["Water To Glass"](https://freesound.org/people/Black_River_Phonogram/sounds/414077) by Black_River_Phonogram, [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)
- `sfx_confirm`, `sfx_happy`, `sfx_worried`, `sfx_streak`: ["Kalimba note 8 / C (diatonic in C)"](https://freesound.org/people/iainmccurdy/sounds/681790) and ["Kalimba note 9 / D (diatonic in C)"](https://freesound.org/people/iainmccurdy/sounds/681791) by iainmccurdy, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), and ["Kalimba (note G)"](https://freesound.org/people/sergeeo/sounds/175579) by sergeeo, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)

## Carousel interaction

Arc positioning adapted from [Circular Carousel by nexus-ui on 21st.dev](https://21st.dev/@nexus-ui/components/circular-carousel) (demo 21951). Responsive radius, 15-degree spacing, cream botanical tiles, continuous autoplay after pointer selection, and keyboard-focus pause replace the original visual treatment. Uses the existing Framer Motion dependency.


Loop reset reviewed against [Infinite Slider by ibelick](https://21st.dev/@ibelick/components/infinite-slider) (demo 1664). Reset-at-boundary becomes a new card cycle key with offscreen entry; no react-use-measure dependency or duplicated carousel track. Botanical background shadows reuse the CC0 rendered thumbnails above.

## Landing composition

Sticky media alongside scrolling chapters adapts [Scroll 01 by felipemenezes098](https://21st.dev/@felipemenezes098/components/scroll-01) (demo 18041). Its mobile/desktop split and sticky composition use the existing Framer Motion and local SVG cutaway, without additional dependencies. Source retrieved through MCP `21st_5`, after `21st_4` search, with a 2.5-second gap.

Compact brand and footer layout references [Minimal Two-Column Footer by ln-dev7](https://21st.dev/@ln-dev7/components/footer-17) (demo 26908), discovered via `21st_6`. Catalog metadata informed composition; footer source was not retrieved.

## Scroll story components

Source retrieved via 21st.dev MCP and adapted to typed props, moss/cream tokens, local SVG visuals, real scenario data, and keyboard/reduced-motion behavior:

- [Sticky Scroll Reveal by manuarora700](https://21st.dev/@manuarora700/components/sticky-scroll-reveal), demo 952, `21st_8`. Uses page scroll and three scenes rather than a nested scrolling container.
- [Animated Tabs by preetsuthar17](https://21st.dev/@preetsuthar17/components/animated-tabs), demo 1962, `21st_9`. Controlled sensor/scenario buttons with native semantics and arrow-key selection.
- [Reading Text Reveal by waleedkibhen](https://21st.dev/@waleedkibhen/components/reading-text-reveal), demo 9386, `21st_10`. Readable muted words become cream; full text remains accessible.

Fetches were sequential, separated by 2.5 seconds. Existing Lenis smooths page scroll; existing Framer Motion handles reveal and scene transitions. No new dependencies.

## Popular component refinement

Popularity checked on 21st.dev's live **Popular** collection on 2026-10-01, rather than treating relevance-ranked MCP search as a popularity ranking.

[Spotlight Card by jahed](https://21st.dev/@jahed/components/spotlight-card), demo 2487, appeared in the homepage Popular row with 8.2k saves. Source retrieved through `21st_4`. Landing experiment and dashboard metric cards reuse its pointer-following radial border, adapted to local pointer coordinates, solid moss/sage surfaces, native touch scrolling and reduced motion. No document-level listener, blur or color-changing glow.

[Container Scroll Animation by manuarora700](https://21st.dev/@manuarora700/components/container-scroll-animation), demo 1081, appeared in the Popular row with 9.8k saves. Source retrieved through `21st_6` after `21st_5` reached its daily retrieval limit. Adapted in `src/components/ui/container-scroll.tsx` for the experiment workbench; the root story now uses a continuous, unframed stage. Existing Framer Motion maps page scroll to a 16-degree entrance tilt that flattens to zero, plus scale and translation. Real content replaces the demo dashboard; mobile/reduced motion remain static.

[Progress Indicator by anurag-mishra22](https://21st.dev/@anurag-mishra22/components/progress-indicator), demo 20, appeared in the full Popular listing. Source retrieved through `21st_1` after `21st_10` reached its daily retrieval limit. Its active-step concept is adapted in `sticky-scroll-reveal.tsx`: the active marker follows the actual story chapter and links to it; the continuous stage uses a quiet underline. No artificial Back/Continue/Finish demo state is used.

Requests stayed sequential with 2.5-second delays and round-robin server rotation. No dependency added.


## Compact dashboard and controls

[HeroUI Disclosure by hero_ui](https://21st.dev/@hero_ui/components/heroui-disclosure), demo 14029, source retrieved through `21st_4`. Dashboard adapts its progressive disclosure and indicator rotation with native `details/summary` and CSS. Four numeric cards, histogram, quality and daily ranges remain available in one initially closed panel. Native keyboard/focus behavior replaces the source context and ResizeObserver.

[Button by originui](https://21st.dev/@originui/components/button), demo 247 (Show more button), source retrieved through `21st_6`. Existing controls adapt its consistent radius, non-shrinking icons, focus and quiet hover feedback. Existing Radix/shadcn wrappers remain in use; no Slot/CVA dependency added.

Search and source requests rotated through `21st_3` to `21st_7`, with sequential source retrieval and 2.5-second gaps. Botanical hero candidates were reviewed but not integrated because they did not fit this page. Dribbble's plant-dashboard search required human verification; no Dribbble design was retrieved or used.


## Product typography and FAQ

Nunito Sans (SIL Open Font License 1.1) was the simulator font until 2026-11-12; it is no longer shipped.

[Feature Accordion Section by ruixen.ui](https://21st.dev/@ruixen.ui/components/feature-accordion-section), demo 5553. Search through 21st_8; source retrieved through 21st_9. Its question/detail structure is adapted beside the simulator invitation. Real scope explanations replace demo AI, integration, counts and image claims. Native details/summary supplies keyboard behavior and single-open grouping without adding Next.js or an accordion dependency. Browsers without named-group support still expose every answer.

AgroMark (pot, leaves and roots) and matching favicon are original project SVG drawings, not copied from 21st.dev. They identify the same product across landing and simulator.

## Site navigation transition

[Page Transition](https://21st.dev/@su2491251/components/page-transition), su2491251, demo 29262. Retrieved through 21st_2 after the 21st_1 daily quota was exhausted, with a 2.5-second fetch gap. Adapted the fade pattern with native View Transition snapshots; omitted stairs, waves, full-screen demo controls, and artificial timers. Landing stays mounted until the real app module finishes loading. A delayed status chip reports slow requests without replacing the page. Unsupported browsers use a short CSS opacity fade; reduced motion disables decorative transitions.

## Dashboard care annotations

[Activity Timeline](https://21st.dev/@olewandowski1/components/timeline-3), olewandowski1, demo 28340. Metadata through 21st_3; source retrieved through 21st_7 after 21st_4, 21st_5 and 21st_6 reported exhausted quota. Consecutive code requests were spaced by 2.5 seconds. Adapted its ordered activity/time rows to real planting, watering and fertilizer records next to chart markers. Native details/summary and the project's icons (Lucide at the time, Phosphor since 2026-11-12) replace avatars, badges, registry utilities and team demo data. No new dependencies or remote assets are used by the app. Source snapshot is in .tmp/dashboard-assistance/activity-timeline-source.tsx.
## Continuous narrative (2026-10-02)

[Corn Revolution, RESN / Pioneer](https://cornrevolution.resn.global/#), supplied by the user. Playwright captured ten main scroll checkpoints and 45 intermediate transition screenshots after loading, at 1440 × 900. Observed structure: hero specimen, genetic foundation, selection, seedling, field testing, and result. Object continuity, progressive camera focus, concise contextual text, and restrained progress navigation inform the Tane root story. Its single local SVG pot opens to reveal roots and probes; the camera zooms with page scroll. Existing 21st.dev Sticky Scroll Reveal and Progress Indicator are adapted, without another source fetch or dependency. No reference branding, proprietary text, models, textures, audio, scripts, or claimed farming results are reused.


## First observation and action review (2026-10-03)

[Minimal Welcome Onboarding](https://21st.dev/@ziegfiroyt/components/onboarding3), ziegfiroyt, demo 29517. Search through 21st_1; source retrieved through 21st_2. Its icon, heading and brief next-step structure inform the dashboard state before two samples exist. Existing AgroMark and inline layout replace demo branding, animation and duplicate CTA.

[Toast](https://21st.dev/@shugar/components/toast), shugar, demo 3977 (Undo demo). Search through 21st_3; source retrieved through 21st_4. The message plus explicit undo action is adapted to persistent inline watering feedback beside care controls and on the dashboard. No global toast store, timer, portal or utility dependency; cancellation uses validated session metadata and expires at the next sample.

Requests were sequential with 2.5-second spacing and round-robin rotation. Native browser printing handles the session summary; Three.js InstancedMesh batches the existing five flower placements. No additional component source or dependency is claimed for those changes.


## Botanical studio and project origin (2026-10-03)

[Interactive Timeline](https://21st.dev/@shadcnspace/components/timeline-02), shadcnspace, demo 28276. Search through 21st_5; source retrieved through 21st_6. Adapted selection of a milestone and its visual/text to the evidenced Concept, Rules and Browser Simulator stages. No fictional dates, awards, team claims, source imagery, scrollIntoView effect or new UI dependency. Native milestone buttons handle keyboard selection; local PlantIllustration opens the pot as the narrative develops.

[Statistics Card 10](https://21st.dev/@sean0205/statistics-card-10), sean0205, demo 4245. Search through 21st_7; source/demo retrieved through 21st_8. Its primary-value and two supporting-row hierarchy informs the sensor panel. Financial demo values, percentage trends, menus and registry wrappers are omitted. Dashboard readings and the interactive specimen use actual session state; the specimen is a visual illustration and never changes sensor readings. Sources were retrieved sequentially, more than 2.5 seconds apart.
## Spatial studio and milestone disclosure (2026-10-03)

[Spatial Product Showcase](https://21st.dev/@daiwiikharihar/components/spatial-product-showcase), daiwiikharihar, demo 9679. Search through `21st_9`; source/demo retrieved through `21st_10`. Adapted its specimen stage and local mode dock to the existing PlantIllustration and native radio segmented control: Tanaman / Penampang. Three actual readings share the stage column; trend detail is initially closed. Local sky colors use moss/ivory tokens. Product demo assets, remote images, blur/glow and registry dependencies are omitted.

[Feature 197](https://21st.dev/@shadcnblockscom/components/accordion-feature-section), shadcnblockscom, demo 688. Search through `21st_1`; source/demo retrieved through `21st_2`. Adapted its selectable vertical feature rows beside a persistent illustration to Concept, Rules and Browser Simulator. Native buttons expose exactly one description through aria-expanded/aria-controls and support arrow-key selection; no new accordion dependency, demo claims or fictional history.

Requests were sequential with round-robin rotation and at least 2.5 seconds between them. Existing Framer Motion, CSS and native controls provide interaction and reduced-motion behavior. Source bundles are preserved in `.tmp/21st-studio/source-bundles.json`; no dependency added.

## Selected component map applied (2026-10-04)

[Scroll Word Reveal](https://21st.dev/@motiondotdev/components/motion-scroll-word-reveal), motiondotdev, demo 24525. The fetched per-word progress windows now drive MotionValue opacity directly in reading-reveal.tsx, replacing discrete state updates. Page scroll/Lenis replaces the nested demo scroller; resting opacity 0.66 keeps the narrative readable. Full screen-reader text and reduced motion remain available. No blur or extra motion dependency.

[Segmented Control](https://21st.dev/@halaska-studio/components/segmented-control), halaska-studio, demo 34763. Its inset track, raised sliding thumb and selected-label hierarchy refine the existing radio control. Native radios and existing Framer Motion retain keyboard/focus and reduced motion. Source theme/context kit, blur and resize measurement are omitted.

[Progress Metric Card](https://21st.dev/@makviesainte/components/progress-metric-card), makviesainte, demo 15024. The headline/chart hierarchy is adapted to the average tile inside Analisis statistik. Existing chartSegments and native SVG render the selected metric, retaining gaps for failed/unmeasured readings and missing hours. The chart shows at most 120 recent samples, labelled when truncated; the average uses all selected valid readings. Empty pH produces an empty state. Financial deltas, skeleton/demo data and Recharts/helper dependencies are omitted.

Sources were already retrieved sequentially through 21st_7, 21st_8 and 21st_9, separated by 2.5 seconds, and reused from .tmp/21st-studio/component-map-source-bundles.json. Dynamic Island, Dock and Bento are not added by this integration. No dependency added.

## Android Liquid Glass and island (2026-12-12)

The Android tab bar refracts the screen behind it with [Kyant Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) 1.0.6 and its capsule shape from [Kyant Shapes](https://github.com/Kyant0/Shapes) 1.2.0 (both Apache-2.0); the frosted fallback is [Haze](https://github.com/chrisbanes/haze) (Apache-2.0). The island and tab-lens sounds are synthesised in code (`UiSounds`), with no recorded audio.

The glass controls are ported from the source of [Liquid Glass UI](https://liquidglass.onemorethink.dev) by Bilal Abdullah Gürşen ([MIT](https://github.com/bilalgursen/liquid-glass/blob/main/LICENSE), Copyright (c) 2026 Bilal Abdullah Gürşen, commit 38ed8b9): switch, sliding selection, tab bar, press and pull of buttons, slide to confirm, the growing menu and the morphing panel keep its springs, formulas and order of events (`LiquidKit.kt`, `SlideToConfirm.kt`, `TanePopup.kt`, `PracticeGlass.kt`), as does the drop that splits off the watering button (`DropButton.kt`). The licence is in `android/licenses/MIT-liquid-glass.txt`. That kit in turn credits Glass HQ's liquid-glass 0.0.2 (MIT) for the press light, the pull and the growing menu, and [unzoid/liquid-glass](https://github.com/unzoid/liquid-glass) (MIT) for the lifted tab lens. The glass itself is drawn by Kyant Backdrop, not by the kit's WebGL2 renderer. Tane's colours are its own, and sliding to delete an account has no flick shortcut. iOS keeps its system controls.

## Page ripple under the island (2026-12-13)

`android/.../PageRipple.kt` ports the gather and ripple of Liquid Glass UI's `glass-gather.ts` (MIT, Copyright (c) 2026 Bilal Abdullah Gürşen) to an AGSL shader: the page leans in towards the island, softens in a ring, lets go and carries one crest outwards. That file is itself ported from GlimmScope, the page effect of [glimm](https://glimm.dev) by Noman Ijaz (MIT). The timings and strengths are the kit's own numbers; the code is rewritten for Android, and for iOS 17+ as a Metal layer effect (`ios/App/Sources/PageRipple.metal`).

The wave that crosses the screen when a watering note is saved is [Distortion Waves](https://libraries.dev/waves) by Jakub Antalik (MIT, Copyright (c) 2026 Jakub Antalik), read from the copy Liquid Glass UI ships in `glass-wave-model.ts` and `glass-wave-renderer.ts` and rewritten as an AGSL shader (`Flood` in `PageRipple.kt`): its timeline, the breathing ring with its lens and light, the uneven colour on the edges and the way that colour drains outwards. The colours are Tane's, and the bend and blur are weaker. The licence is in `android/licenses/MIT-distortion-waves.txt`. The letters of "Siram dicatat" come in one after another as the kit's label does, without its blur.

## Landing page (2026-12-23)

The scenes in `src/landing/` and the 3D files in `public/beranda/aset/` are modelled, lit and rendered for Tane in Blender,
without third-party models or textures. The pictures in `public/beranda/foto/` are generated with GPT Image from Tane's own
renders: the people, places and reviews in them are invented. The order of the scenes was studied from oryzo.ai; none of its
code, models, pictures or text is used. Typeface: Schibsted Grotesk (SIL OFL 1.1), served by Google Fonts.
