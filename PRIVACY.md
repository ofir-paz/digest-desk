# Privacy policy: Digest Desk

Last updated: 3 November 2026

Digest Desk is a reader for a paper digest that **you** produce with your own Claude account. It has no server of its own, no accounts, no analytics, no ads and no tracking.

## What the app stores

On your phone, encrypted (Android Keystore and an encrypted database):

- the editions you read, your reading position, saved papers, quiz answers, schedule changes and requests;
- your profile and subject ratings, if you fill them in;
- your settings;
- the keys you enter: a GitHub token, and optionally a Zotero key and a Claude scheduled-task trigger token.

Android backups are turned off, so none of this goes to Google's cloud backup.

## What the app sends, and where

Only to services you connect yourself, and only what each one needs:

| Service | When | What |
|---|---|---|
| GitHub (your own private repository) | sync | your saved papers, quiz answers, reading positions, schedule changes, requests and profile; it downloads your editions |
| Zotero (zotero.org) | only if you connect it and add a paper | that paper's title, authors and links |
| arXiv (export.arxiv.org) | when adding a paper to Zotero | the paper's arXiv ID, to fetch its full metadata |
| Anthropic (api.anthropic.com) | only if you set up "Start runs from the phone" and tap Get it now | a request to start your own scheduled task |

Links you tap in an edition open in your browser.

## Deleting your data

Settings → Export, import, delete → "Delete all local data" erases all of it from the phone and destroys the encryption key. Data in your own GitHub repository is yours to delete there.

## Contact

Open an issue on this project's GitHub repository.
