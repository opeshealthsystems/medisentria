# Citizen app: design plan

One place on a phone for a person and their children: vaccines, certificates, health centres, concerns, messages, health news. It opens at `/my-health` in the browser, nothing to install; "Add to home screen" gives it its own icon. English and French. Invented people only until the release gates close.

## 1. Measures (all in px, phone 360 to 430 wide)

| Thing | Value | Why |
|---|---|---|
| Side margin | 16 | native list inset on both phone systems |
| Vertical rhythm | 4, 8, 12, 16, 24, 32 | one scale only |
| Top bar | 56, plus the notch area | title 17/600, centred between equal 48 slots |
| Large title (tab pages) | 32/700, letter spacing -0.025 em | scrolls away with the page |
| Bottom tabs | 64, plus the home-bar area; five equal columns | icon 24, label 12 is too small here: 14 minimum |
| List row | at least 56, padding 12 by 16, icon 24, gap 12 | above the 48 touch minimum |
| Group | radius 14, border 1, no shadow | flat |
| Button | 52 high, radius 14, 17/600 | one filled button per screen |
| Field | 52 high, radius 12, text 17 | 16 or more stops iPhones zooming in |
| Text | 17 body, 15 secondary, 14 smallest | |
| Wide screens | the same app, 480 wide, centred on plain paper | no stretched phone |

## 2. Colour (one meaning each)

| Use | Colour |
|---|---|
| Page, group | #F4F6F8, #FFFFFF |
| Text, secondary | #0B222D, #47606B |
| Action | ink #073656; links, selected tab and icons #0B4AA2 |
| Attention: due, waiting | #744408 on #FFF0CC |
| Good: up to date | #14582E on #E3F3E8 |
| Danger: block, cancelled | #A3200F |
| A certificate | its own vaccine colours, only on its card |

No gradient, glow or shadow. Status is always words, never colour alone.

## 3. Movement

Page change: 24 px slide with fade, 220 ms, going back reversed. Pressed rows darken at once. Bottom sheet rises in 260 ms. With "reduce motion" on, nothing moves.

## 4. Icons

Lucide, 24, stroke 1.8. Home, shield with tick (vaccines), speech bubble (messages), map pin (my area), person (me). One icon never has two meanings.

## 5. Pages

| Page | Address | Main action |
|---|---|---|
| Welcome, code, "is this you?" | `/my-health` (not linked yet) | Yes, this is me |
| Home | `/my-health` | next thing due, certificate, tasks |
| Vaccines, one certificate, details | `/my-health/vaccines`, `/my-health/certificates/:id` | show, print, keep on this phone |
| Family, one child | `/my-health/family`, `/my-health/family/:id` | what is due next |
| Centres, one centre | `/my-health/centres`, `/my-health/centres/:id` | send a message |
| Report a concern (3 steps), my reports | `/my-health/reports/new`, `/my-health/reports` | send |
| Messages, one conversation, new | `/my-health/messages`, `/my-health/messages/:id`, `/my-health/messages/new` | write |
| My area, one notice | `/my-health/area`, `/my-health/area/notices/:id` | read |
| Me, who looked, correction, reminders, block | `/my-health/me` and below | |
| Text messages: number, code, on or off | `/my-health/me/texts` | send me a code |
| Checking a certificate | `/verify` (public) | |

Staff work on the other side in "Citizen requests" and on the person's immunisation record (code, children).

## 6. Security

| Risk | Decision |
|---|---|
| Someone else links to my record | A health centre checks the person, then gives a code: 8 characters, once, 7 days, stored only as a fingerprint. The date of birth must match. Five wrong tries lock the account for 24 hours |
| A citizen account reaches staff functions | Its sign-in carries only the mark of a citizen; staff addresses refuse it before any check of roles, and one that is both staff and citizen is refused everywhere |
| Reading another person | Everything is looked up from the linked person; an id that is not theirs reads as not found |
| A lost phone | A new code replaces the old link at once; the person can block a certificate |
| Data left on a phone | Nothing is kept unless the person turns on "Keep on this phone"; only certificates are kept; signing out removes them |
| A stranger's telephone is entered, or someone else reads the message | The number counts only after its code is typed; three codes a day per person and per number; the message names nobody and nothing about health |
| Advice nobody checked | Only advice approved by a second person is shown, with its date |
| Staff names shown to citizens | Role and place only |

## 7. Gap audit of the drawings, with decisions

| # | Gap | Decision |
|---|---|---|
| 1 | "Reminders by SMS": there is no SMS service yet | Reminders in the app. Text messages are offered only where the operator configured a service; they say that a reminder waits, nothing about health |
| 2 | "Send without my name" could not also appear under "My reports" | Said on the form: you will not see it in your list and nobody can answer |
| 3 | "Compared with usual" could reveal small numbers | Words only, never a number; "Too few to show" below the platform's small-number limit |
| 4 | Registered facilities have a code but no public name | A directory of centres kept by the immunisation officer |
| 5 | Notices needed an author and approval | One person proposes, another approves |
| 6 | No empty, loading, error or offline state was drawn | Every page has the four states |
| 7 | The adult's own childhood doses are often unknown | "Not known", never "missed" |
| 8 | A keyboard could cover the message box | The box is part of the page flow and stays above the keyboard |
| 9 | Labels under the tabs in French are longer | Shorter words: Accueil, Vaccins, Messages, Ma zone, Moi |
| 10 | A child over 18 | The link ends on the 18th birthday |
| 11 | Emergencies | Stated on the report and message forms. No emergency number is invented |
| 12 | Print from a phone | Prints the A4 page, as on a computer |
