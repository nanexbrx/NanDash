# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users
The owner of a car with an Orca ADR-9988 NFC headunit (4 GB RAM, 128 GB storage), in Indonesia. Looks at and taps the screen while driving, by day and by night. Most used, in their words: music and lyrics, map and directions, app shortcuts.

## Product Purpose
GoldenDash replaces the stock headunit launcher with one home screen: music with synced lyrics, map and turn hints, shortcuts, clock, weather, speed, volume and brightness.

## Positioning
Works offline: lyrics of songs played before stay on the headunit, and no account is needed. The interface is in Indonesian.

## Operating Context
Mounted in a dashboard, read at arm's length in short glances, in direct sun and at night. Spotify playlists are downloaded and often played without internet. Navigation runs in Google Maps or Waze; GoldenDash reads their notification.

## Capabilities and Constraints
- Native Android Views in plain Java, no libraries, no Gradle; APK around 100 KB. Android 7+.
- Designed on a 1280x720 landscape canvas, scaled to the real screen.
- Light, Dark and Auto themes. Menu bar on the left or right. Speedometer can be hidden.
- The Google Maps route line cannot be shown on the home screen.
- Planned, not built: an offline voice assistant in mixed Indonesian and English.
- Undecided: exact screen size and Android version of the user's headunit.

## Brand Commitments
Name: GoldenDash. The previous glass-card look is not binding: the user said it "terasa ai slop".

## Evidence on Hand
Screens of the previous UI in `docs/`. No photos, logo or custom artwork.

## Product Principles
- Readable in one glance: primary text at least 32 dp, supporting text at least 24 dp, touch targets at least 76 dp (Google Design for Driving).
- Music, map and shortcuts come first; everything else supports them.
- Every state is honest: offline, no lyrics, no GPS and nothing playing each say so.
- Stays light: idle CPU and memory matter on a headunit.

## Accessibility & Inclusion
Contrast at least 4.5:1 for all text and icons. Night use needs light text on a dark ground.
