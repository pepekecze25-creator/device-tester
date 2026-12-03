# Purrin Phone Tester

All-in-one Android phone diagnostic app. Test every component of your phone in one place.

> Made with the help of a local AI (Qwen3.8).

## Tests Included

| Test | What it checks |
|------|---------------|
| **DRAW / TOUCH** | Screen touch response, S Pen detection + pressure |
| **SPEAKER** | Top (earpiece) + Bottom (loudspeaker) audio output |
| **WIFI / BT / MAC** | WiFi connection, MAC address, Bluetooth status |
| **CELLULAR** | Mobile data, network type (2G/3G/4G/5G), signal |
| **DISPLAY** | Fullscreen solid colors (dead pixel test) |
| **BUTTONS** | Physical button/key detection |
| **GPS** | Accuracy, lat/lon, movement detection, compass |
| **CAMERA** | Live preview of all camera lenses |
| **MICROPHONE** | Input level detection |
| **BRIGHTNESS** | Cycles 100% → 0% → 100% to test panel |
| **VOLUME LOCK** | Locks speaker at 70% |
| **DEVICE INFO** | CPU, RAM, Storage, IMEI + barcode |

## Features

- 100% brightness on open
- Screen stays on (no sleep)
- Fullscreen (no status bar)
- Locked portrait orientation
- Back button on every screen
- Factory reset (double-tap R button, bottom right)
- S Pen / Stylus detection
- GPS movement detection (accelerometer)
- Works on any Android 7.0+ device

## Build

Built with GitHub Actions. Push to `main` triggers auto-build + release.

## License

MIT
