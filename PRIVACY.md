# Nina Pocket: privacy policy

Effective 16 December 2026. This policy covers the Nina Pocket app (`live.nina.pocket`), published by Nina AI Labs.

## In short

Nina runs on your phone. There is no Nina server: the developer receives none of your data. What leaves the phone
goes only where you send it, on your own key and your own account, and stays under your control.

## What stays on your phone

- Her memory and her log of what was said and done.
- Your keys (the Gemini key, and the Google sign-in if you choose it).
- The camera, when you switch it on to let her notice someone in front of the screen. Its frames stay in memory, one
  at a time, and are never stored, sent or logged. Only the result is kept: someone is there or not, and how near.

Removing the app, or clearing its data, deletes all of it.

## What leaves your phone, and where it goes

- **Your voice and what you type to her** go to Google's Gemini API, over an encrypted connection, with your own
  Gemini key in your own Google project. Google handles that data under the terms you accepted for that key
  (https://ai.google.dev/gemini-api/terms). Nina AI Labs never receives it.
- **Your Google Tasks and Calendar**, only after you sign in to Google and consent. Nina reads and changes them
  directly with Google, on your account.
- **Requests you make**: music on YouTube, the weather (Open-Meteo, by the place you name: the app has no location
  permission), travel connections (Transitous). Only the request itself is sent.
- **Your own home Nina**, if you pair the phone with it, over your network.
- **A report you choose to send**: if you report an answer of hers from the app's settings, the app shows you what the
  report contains (your concern and the last part of the conversation) before you send it. Nothing is sent without
  your action.

## What the app never does

No advertising, no advertising ID, no analytics or tracking, no crash reporting to us, no selling or sharing of data,
no location tracking, no reading of your contacts.

## How she acts

Every action she takes in your home or your accounts goes through her rules engine (linear logic). Each one is
decided by a rule you can trace in her log, and an action no rule allows is not taken.

## Children

Nina Pocket is meant for adults (18 and over) and is not directed at children.

## Changes and contact

Changes to this policy are published in this file, with its history at
https://github.com/nina-ai-dev/nina-pocket/commits/main/PRIVACY.md. Questions: open an issue at
https://github.com/nina-ai-dev/nina-pocket/issues.
