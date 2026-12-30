# Pirogram features

Custom features in this customised Telegram client. Concepts from Telegram's
@designers channel and the designers below; all Android code reimplemented
for Pirogram (sources were iOS/web prototypes unless noted), with credit.

| # | Feature | Source / designer | Status |
|---|---------|-------------------|--------|
| 0 | Hide phone number (spoiler dots, tap to reveal) on own profile + Settings | Pirogram | Implemented, default hidden |
| 1 | Black hole clear-chat animation | riveauxmia/telegram-black-hole-delete (iOS prototype, no licence — concept only) | Implemented (stylised pills, tap to skip) |
| 2 | Time Capsule | rouk69/telegram-tt (GPL-3.0 web; no capsule code found) | Feasible version: scheduled message + frosted countdown card for sender. NOT sealed for recipient (needs server/both clients) |
| 3 | Multi-action swipe (pin/mute/read/archive panel) | @designers / riveaux concept | Implemented, new swipe-gesture mode, default for fresh installs |
| 4 | Currency converter (highlight prices, tap/long-press to convert to INR) | haoadmakfbjkvba/telegram-currency-converter (iOS Swift) | Implemented; frankfurter.app rates, 12h cache, offline fallback |
| 5 | Cache cleanup mini-game (drag duck, sweep scraps) | rybalko61/telegram-cache-sweep (iOS, GPL-2.0-or-later, Stanislav Rybalko) | Implemented in main Clear Cache flow, real progress |
| 6 | Cashtags ($GRAM/$BTC live price + sparkline sheet) | IlyaGrshin/FeedPrototype (iOS, GPL-2.0) | Implemented, Binance public data mirror, no buy button |
| 7 | Account switcher (swipe Profile avatar) + compact nav toggle | VaxobjanovDev/telegram-account-change (web showcase, ISC) | Implemented; compact nav opt-in in Settings |

Identity: Navy Blue Thandle-gradient icon (alternate icons: Amber, Emerald,
Pacific Cyan, Mexican Pink, Electric Purple), Pirogram onboarding/header,
customised-client About line. No Premium faking, ghost mode or anti-delete.
