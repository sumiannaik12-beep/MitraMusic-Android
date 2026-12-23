# Mitra Music — Website

This folder contains the public-facing web preview for Mitra Music. The Android app remains in the repository root/project files; this website is kept isolated in `website/`.

## Preview locally
Open `index.html` in a modern browser, or serve this folder with any static HTTP server.

## Deploy with GitHub Pages
The workflow in `.github/workflows/deploy-website.yml` publishes this folder to GitHub Pages on pushes to `main`. In repository Settings → Pages, set the source to **GitHub Actions** if it is not already selected.

## Current scope
- Responsive dark music discovery UI.
- Search and language/genre filters for clearly labelled demo entries.
- Local playback for user-selected audio files.
- No audio files are uploaded by the page.

## Important licensing and quality notes
This preview does **not** include a global streaming catalogue. Public on-demand streaming requires the relevant sound-recording and composition rights, territorial permissions, and an authorized catalogue/distribution API. Lossless playback is possible only when the licensed source supplies a lossless master/stream and the browser/device supports its codec and delivery path. Do not scrape or re-host copyrighted recordings without permission.
