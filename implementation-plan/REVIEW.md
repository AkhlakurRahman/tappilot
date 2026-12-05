# TapPilot plan review — 27 September 2026

**Verdict:** The v1.0 documents describe the desired helper clearly, but do not establish that it can work reliably with the actual Fleetlary app. The revised [implementation plan](TapPilot_Implementation_Plan.md) adds evidence gates and replaces assumptions that could cause repeated actions or false success feedback.

Reviewed both `TapPilot_Implementation_Plan.md` and the text of the six-page `TapPilot_User_Guide.pdf`. No Android project, device evidence, build or tests existed in this checkout at review time. Android API assumptions were checked against official sources linked in the plan. This is a documentation review, not verification of Fleetlary compatibility.

| Priority | Finding in v1.0 | Change in v1.1 |
|---|---|---|
| Blocking | Real package, actual workflow and accessible selectors unknown | Device feasibility gate before full implementation |
| Blocking | No observed trustworthy success selector | No success chime until explicit acceptance evidence is validated |
| High | 900 ms cooldown can click the same persistent offer again | One-attempt latch released only by a validated new-offer boundary |
| High | Text-bound gesture cannot be bound atomically to Fleetlary | Recommend node-only v1; defer gesture mode pending owner decision |
| High | Button disappearance can indicate expiration/loading | Classify as unknown, never inferred acceptance |
| High | Service export advice differed from Android's documented setup | Document exported service protected by BIND_ACCESSIBILITY_SERVICE and device binding test |
| High | Gesture capability omitted despite planned dispatchGesture | Document required capability if a future gesture variant is approved |
| High | Screen-awake assumption had no supported mechanism | Explicit device/setup gate; no claim that background activity flags keep Fleetlary awake |
| High | Missing OFF/restart/lock and stale callback behavior | Session generation, default-disarmed lifecycle and final dispatch gate |
| Medium | ID matches and arbitrary clickable ancestors too permissive | Validate context, enabled/visible state, unique candidate and measured ancestor relationship |
| Medium | No handling of incomplete trees or transient disappearance | Coverage states; incomplete scans cannot reset latch or prove absence |
| Medium | “Inspect no other apps” conflicted with root enumeration | Define minimal ownership/window metadata checks versus forbidden content traversal |
| Medium | Build prompt left important behavior to the implementer | Ordered milestones, planned file ownership, contracts, adversarial tests and release gates |
| Medium | Multiple sound paths could duplicate feedback | One audio path plus optional silent notifications; independent permission tests |
| Medium | Ten live tests alone were insufficient | Synthetic stress tests, negative cases, latency measurements and stationary soak |
| Medium | PDF would conflict with revised requirements | Mark historical and require updated/render-verified guide before release |

The revised recommendations are deliberately explicit: node-only actions, confirmed-only success audio and manual re-arm after service interruption. They reduce accidental actions but can miss an offer when identity or visibility is ambiguous. The owner should review those trade-offs; no live app behavior was changed.

## Inputs requested

The owner confirmed a **Pixel 8 Pro** and that **one tap on `Start Tour` immediately accepts an offer**, with no Android-version preference. Use the installed stable Android release for initial testing. Still collect the exact OS/app versions, package and sanitized selector evidence on the phone. The plan includes commands and a validation checklist; do not send raw customer-data dumps.

## Completion criteria for this review

- [x] Read both planning artifacts and inspect repository state.
- [x] Check critical Android assumptions against official documentation.
- [x] Replace conflicting implementation guidance with a consistent recommended design.
- [x] Add measurable gates and an execution sequence.
- [x] Identify remaining owner/device inputs without inventing values.
- [ ] Real-device evidence and owner decisions: required before claiming implementation readiness.
