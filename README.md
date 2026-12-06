# GMic Voice Chat

Use your phone as the microphone in Simple Voice Chat, with the GMic phone app, and no audio driver or virtual cable.

## Requirements

- Minecraft 26.1 to 26.3 (built and run on 26.1.2), client only.
- Fabric Loader (with Fabric API), NeoForge or Forge.
- Simple Voice Chat 2.6.0 or newer.
- The GMic app on the phone. The GMic app on Windows is optional (see below).

## How it works

The mod adds a microphone named "GMic (phone)" to Simple Voice Chat; pick it in Simple Voice Chat's microphone settings. On a PC with no microphone it is used automatically. Push-to-talk, voice activation, mute and the microphone test work as with any other microphone.

The phone's audio reaches the game in one of two ways:

- **Straight to the game:** the phone finds the game on the same Wi-Fi (listed as "PC name (Minecraft)") and connects to it. The first time, the game asks in the chat whether to accept the phone: click **[Accept]** or **[Refuse]**. No GMic app on the PC is needed.
- **Through GMic on Windows:** with "Other compatible apps" turned on in its settings (Extra compatibility), the GMic Windows app passes on whatever phone it receives, over Wi-Fi, Bluetooth or USB cable, with its own settings.

By default both are on, and audio from the GMic Windows app wins while it is streaming. Without a phone the microphone is silent.

## Setup screen

Press **J** (change it in Controls), type `/gmic`, or use the "GMic" button in Simple Voice Chat's menu (V), the "GMic setup" button in its microphone list, or the mod list's config button. It is drawn like Simple Voice Chat's own screens and shows, live:

- where the phone's audio comes from (both ways, only straight to the game, or only through GMic on Windows), and whether a phone is connected and sending;
- a phone asking to connect, with Accept and Refuse;
- whether Simple Voice Chat is using GMic, with a button to make it;
- a level bar that moves when you talk to the phone, and the volume;
- "How to connect", which explains both ways and shows this PC's address for a phone that does not find the game.

## Commands

| Command | Permission | What it does |
| --- | --- | --- |
| `/gmic` | none (client) | Opens the setup screen |
| `/gmic status` | none (client) | Shows where the audio comes from and whether a phone is connected |
| `/gmic allow` | none (client) | Accepts the phone that is asking to connect; it is remembered |
| `/gmic deny` | none (client) | Refuses the phone that is asking to connect |
| `/gmic forget` | none (client) | Forgets every accepted phone |

## Configuration

| File | Setting | What it does |
| --- | --- | --- |
| `config/gmic_voicechat.json` | `enabled` | Offer the GMic microphone (default `true`) |
| | `mode` | `auto` (both ways in), `standalone` (phone straight to the game) or `app` (only through GMic Windows) |
| | `standalonePort` | Port the phone connects to; audio uses the port two above (default `19830`) |
| | `discoverable` | Announce the game on the local network so the phone lists it (default `true`) |
| | `port` | Port of GMic Windows' local audio output (default `19825`) |
| | `useWhenNoMicrophone` | Use GMic by itself when the PC has no microphone (default `true`) |
| | `gain` | Volume of the phone's audio, `1.0` is unchanged |
| | `maxBufferMs` | Most audio kept waiting before the oldest is dropped (default `200`) |
| | `trustedDevices` | Phones accepted with `/gmic allow` |

## Support

Discord: https://discord.gg/DhBbAzugZ9
