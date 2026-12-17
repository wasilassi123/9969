# Laptop Remote — Android client

Android-only client project using Kotlin, Jetpack Compose, Material 3, a ViewModel,
Firebase Authentication/Firestore, and WebRTC. **No laptop host agent is included.**

## Important status
This is a starter implementation of the client UI, Firebase data access, PIN hash
matching, WebRTC offer/answer flow, and JSON control protocol. It has not been built
against your specific host agent or tested end-to-end. The host must implement the
same Firestore schema, create the answer to the phone's offer, exchange ICE
candidates, publish its screen track, and accept the `control` data channel.
A STUN-only configuration may fail across NATs; production use generally needs a
proper TURN server. Do not assume remote input works until tested with your own
authorized host.

## Requirements
- Android Studio with JDK 17
- Android SDK 35
- A Firebase project with Authentication > Google enabled
- A registered Android app with package `com.example.laptopremote`
- `app/google-services.json` downloaded from Firebase Console

The Google Services Gradle plugin needs `google-services.json`. This file is not
included because it contains project-specific Firebase configuration. Put it at
`app/google-services.json`; never commit private service credentials or local
auth/config files to a public repository.

## Build/run
1. Open this folder in Android Studio.
2. Add `app/google-services.json`.
3. Sync Gradle.
4. Enable Google provider in Firebase Authentication and add your debug/release
   SHA-1 and SHA-256 fingerprints in Firebase project settings as required.
5. Run on an Android device (WebRTC behavior is best tested on a physical device).

If Gradle sync fails, first check the JDK/Gradle versions and network access to
Google Maven, Maven Central, and the WebRTC artifact repository.

## Firestore model — strict contract
- `users/{uid}/devices/{deviceId}`:
  - `name: string`
  - `os: "windows"`
  - `online: boolean`
  - `pinHash: string`
  - `lastSeen: timestamp`
- `sessions/{sessionId}`:
  - `deviceId`
  - `uid`
  - `status: "requesting" | "accepted" | "rejected" | "connected" | "ended"`
  - `offer: { type, sdp }`
  - `answer: { type, sdp }`
  - `createdAt: timestamp`
- `sessions/{sessionId}/phoneCandidates/{id}`:
  - `candidate`, `sdpMid`, `sdpMLineIndex`
- `sessions/{sessionId}/hostCandidates/{id}`:
  - `candidate`, `sdpMid`, `sdpMLineIndex`

The phone creates `sessions/{sessionId}`, writes its offer to `offer`, writes local ICE
candidates to `phoneCandidates`, reads the host's `answer` and `hostCandidates`, and
updates status to `ended` on disconnect. The host must update the session to
`accepted`/`rejected` and eventually `connected`/`ended` as appropriate. Rules must
allow only authenticated owners and the intended host identity to read/write each
document.

## PIN hashing
The client matches the host utility exactly:
`lowercase_hex(SHA256(UTF8(deviceId + ":" + six_digit_pin)))`

It compares hashes against devices visible under the currently signed-in user's
`users/{uid}/devices` collection. The PIN is not transmitted in the session document.
A six-digit PIN has limited entropy; host-side rate limiting and short PIN expiry are
strongly recommended.

## Data channel contract
Open one WebRTC data channel named **`control`**. Messages are UTF-8 JSON, one JSON
object per event, and every object has a `type` field.

```json
{"type":"mouse_move","dx":10,"dy":-5}
{"type":"mouse_abs","x":0.5,"y":0.25}
{"type":"click","button":"left","action":"click"}
{"type":"click","button":"right","action":"down"}
{"type":"click","button":"middle","action":"up"}
{"type":"double_click","button":"left"}
{"type":"scroll","dx":0,"dy":-3}
{"type":"key","code":"KeyA","action":"down"}
{"type":"key","code":"KeyA","action":"up"}
{"type":"text","value":"hello"}
{"type":"system","command":"volume_up"}
{"type":"system","command":"volume_down"}
{"type":"system","command":"mute"}
{"type":"system","command":"brightness_up"}
{"type":"system","command":"brightness_down"}
{"type":"system","command":"lock"}
{"type":"settings","quality":"low"}
{"type":"settings","quality":"medium"}
{"type":"settings","quality":"high"}
{"type":"disconnect"}
```

Host-to-phone examples:
```json
{"type":"screen_info","width":1920,"height":1080}
{"type":"ack","ok":true}
```

Valid values:
- click `button`: `left | right | middle`
- click `action`: `click | down | up`
- key `action`: `down | up`
- settings `quality`: `low | medium | high`
- mouse_abs `x` and `y`: normalized to 0.0–1.0

## Controls and limitations
- The UI includes device listing, PIN pairing, connection status, remote video surface,
  keyboard text sending, modifier key taps, Esc/Tab, volume/brightness commands,
  quality selection, keep-screen-awake setting, and disconnect.
- Current touch handling is a baseline: tap sends left click; two-finger gesture handling
  is approximate. Long-press right click, reliable pinch zoom, modifier key hold/release,
  proper touchpad gesture state, and a complete Hindi localization need additional
  device testing and refinement before calling this production-ready.
- Google Sign-In requires the Firebase-generated `default_web_client_id`, which is
  supplied by the Google Services plugin when `google-services.json` is configured.
- Firestore rules are not included or auto-published. Test with restrictive rules;
  never use public read/write rules for remote-control sessions.
