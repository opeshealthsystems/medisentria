# Settings screen

Path: `/administration/settings` (sidebar group Administration). Cross-cutting tool, not one of the 60 specified modules.

Shown only with the server capability `administration.settings.read`; the propose form needs `administration.settings.propose`, approve and reject need `administration.settings.decide`.
Each setting has one card: plain-language name and description (EN/FR, from the server catalogue), value in force, allowed range, pending proposals, a propose form with reason, and history.
A person's own proposal shows no decision buttons. Approval needs a fresh two-step sign-in; the server refuses without it and the screen offers to verify again.
