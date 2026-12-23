# Lossless audio and public catalogue integration

## What the website supports now
The browser player accepts local audio files. It labels FLAC, ALAC, WAV and AIFF as lossless-source formats and labels other supported files by extension. The label describes the file/container family only; it does not verify bit depth, sample rate, mastering quality, or bit-perfect output. Actual playback depends on browser and device codec support.

## Why a licensed catalogue is still needed
A public streaming catalogue cannot be populated by copying songs from other services. Mitra Music needs written rights for on-demand streaming, territories, public availability, artwork/metadata usage, and any commercial model. A provider's ordinary consumer subscription is not automatically a redistribution licence.

## Provider research notes
- Qobuz advertises Hi-Res streaming and directs product/device integrations to its partnerships team. Access is partnership-led, so Mitra Music needs approval and technical terms before implementation. See https://www.qobuz.com/gb-en/page/annonceurs-partenariats
- Jamendo's developer API exposes a Creative Commons catalogue, but its API terms require compliance with each track's displayed licence and restrict commercial use without a separate agreement. Its terms also prohibit designing the app around offline access/caching. Do not present it as an all-label or guaranteed lossless catalogue. See https://devportal.jamendo.com/api_terms_of_use and https://developer.jamendo.com/v3.0
- SoundCloud's developer documentation says listener playback is transcoded (for example to AAC), even if the uploaded source was FLAC. It is therefore not a guaranteed FLAC-stream source. See https://developers.soundcloud.com/docs/api/guide

## Next production milestone
1. Obtain a written streaming/distribution agreement from a catalogue provider or rights holders that explicitly covers a public website, on-demand playback, India (and any other target territories), and lossless delivery.
2. Obtain the provider's approved API documentation, test credentials, stream-token flow, attribution requirements, and permitted caching rules.
3. Implement a server-side adapter. Keep API secrets on the server (never in website JavaScript or GitHub commits). Return only provider-authorized metadata and short-lived playback URLs.
4. Add user accounts, playlist storage, abuse controls, privacy policy, takedown/contact process, and monitoring before opening registration publicly.

## Required provider contract for the adapter
The adapter must provide:
- Search: query, page/cursor, and territory.
- Track details: stable provider ID, title, artist, album, artwork URL, explicit content rating, rights/territory availability.
- Playback authorization: a short-lived signed stream URL and the actual delivered codec, bit depth and sample rate when the provider can verify them.
- Rights metadata: licence/attribution text and expiry or territory restrictions.

Never infer lossless quality from a filename or marketing tier. Display the actual stream format and technical properties returned by the provider; otherwise label quality as unknown.
