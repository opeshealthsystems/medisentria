# Printed documents

A cross-cutting tool on every page, not one of the 60 specified modules, so it is not listed in `routes.json`. How it works: `docs/design/printed-documents.md`. How to use it: `docs/release/printed-documents.md`.

| Where | What | Who |
|---|---|---|
| Title line of every page with figures, a list or a record | **Print / PDF** opens the preview | whoever holds the read permission of something that can be printed there |
| `/account`, "Documents I printed or downloaded" | own documents, withdraw | everyone signed in, own documents only |
| `/verify-document` | is this number genuine | everyone, signed out too |

The square code on a document opens `/verify-document#n=NUMBER`; the part after `#` is not sent with the page address.

To add a document: one row in `apps/web/src/print/catalogue.ts`, one definition in `definitions/`, and, for a new kind, one row in `PrintedDocumentService.KINDS`. A test compares the three.
