# Meow Melody Online Features Plan

Scope is limited to the user's approved features:
1. Cloud account, backup and cross-device sync.
2. Online lyrics improvements using the existing LRCLIB integration.
3. Online artwork and metadata suggestions using MusicBrainz and Cover Art Archive.

The previously discussed Smart Mix / feature 6 is explicitly excluded.

## Existing implementation to preserve

- Room database is version 3 and already stores playlists, playlist entries, user metadata, lyrics cache, bookmarks, and listening history.
- BackupManager already exports/imports a versioned JSON backup.
- LyricsRepository already prioritizes Room/SAF/sidecar lyrics and performs an explicit LRCLIB lookup through Vercel.
- Vercel already exposes /api/lyrics and /api/search.
- MediaStoreScanner provides local metadata and artwork URIs. Local artwork must remain preferred.
- Coil 2.7.0 has memory/disk caching configured in MeowMelodyApp.

## Architecture

- Android remains the source of truth for local audio files and playback.
- Supabase Auth provides Google OAuth sessions.
- Supabase Postgres stores only account-owned backup metadata; no audio files or device file paths.
- Vercel Functions validate Supabase access tokens and proxy sync and metadata provider requests.
- WorkManager performs constrained, retryable background sync. It is not an exact-time scheduler.
- Room caches remote metadata and keeps all playback paths independent of network calls.

## Cloud payload

Cloud payload must use stable track keys derived from normalized title, artist, album, and duration; never use MediaStore numeric IDs as cross-device identifiers. Playlist identity must be stable across devices. Missing local tracks must not cause the cloud playlist item to be silently discarded. Cloud writes use optimistic revision checks and must not overwrite a newer cloud revision.

## Metadata and artwork

- Search is explicit or on-demand, never for every track during library scan.
- MusicBrainz requests must be globally conservative, identify the application with User-Agent, and respect the published one-request-per-second limit.
- Cache search results at Vercel and in Room.
- Cover Art Archive images are suggestions; local artwork and user metadata overrides remain higher priority.
- User must confirm metadata changes before they replace custom values.

## Release gates

- Non-destructive Room migration and schema validation.
- Unit tests for stable identity, merge/conflict behavior, and API input validation.
- Vercel API checks for missing configuration, invalid sessions, provider errors, and cache headers.
- Android debug and release builds.
- Existing playback, queue, EQ, and library tests remain green.

## External setup dependency

A Supabase project and Google OAuth provider configuration must be created by the account owner. Vercel currently has no Supabase environment variables configured. The repository contains the SQL migration and setup instructions, but a live cloud account cannot work until the owner supplies the Supabase project URL and anon key and configures Google OAuth.
