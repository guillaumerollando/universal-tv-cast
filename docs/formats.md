# Supported formats

## Streams

- **HLS**: MPEG-TS or fragmented MP4 (CMAF) segments, separate audio rejoined (TS and MP4), AES-128, byte ranges,
  live streams, discontinuities (`#EXT-X-DISCONTINUITY`, e.g. inserted ads) with a re-aligned clock. The H.264
  variant is preferred over HEVC for the TV.
- **DASH** (`.mpd`, without DRM): `SegmentTemplate` (`$Number$`, `$Time$`, `SegmentTimeline`), `SegmentList`,
  `SegmentBase` / in-file index (`sidx`, multi-level). Sent to the TV as one continuous MP4 stream, video and audio
  muxed back together. Live DASH plays on the phone only.
- **Files**: MP4, MKV, WebM, MOV, AVI, TS, sent as they are: the TV decides what it can decode.
- **IPTV channels**: HTTP(S), UDP / RTP multicast (relayed as HTTP by the phone), RTSP (phone only).

## Subtitles

SRT, WebVTT (also segmented), ASS / SSA, TTML / EBU-TT-D / IMSC, WebVTT and TTML inside MP4 (DASH); tracks embedded
in MKV / MP4 (chosen on the phone, otherwise handled by the TV). External subtitles are converted to what the TV
accepts.

## Audio tracks

Selectable for HLS, DASH, MKV / WebM, MP4 / MOV and TS; on the phone, for any format the player reads with several
tracks. A DLNA TV always plays the first track, so the relay hides the other tracks in the file on the fly (a few
bytes, nothing is copied).

## Devices

- **Google Cast**: Chromecast, Google TV, Android TV, TVs with Chromecast built in (`play` flavor).
- **DLNA / UPnP renderers**: Samsung, LG, Sony, Philips (including Titan OS), Panasonic, Hisense and most smart TVs.
- **Not supported**: Amazon Fire TV out of the box (neither Cast nor DLNA), unless a DLNA receiver app is installed
  on it. Only devices that are switched on are listed.

## Not possible

- DRM-protected video (Widevine, FairPlay, PlayReady): Netflix, Disney+ and similar services.
- YouTube.
- Sources only available in HEVC, AV1 or VP9 when the TV cannot decode them: the phone does not transcode.
- Screen mirroring: the app sends a video, not the phone screen.
