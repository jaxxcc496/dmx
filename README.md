# DMX Controller (Android)

An Android USB-DMX512 controller starter app. It provides USB serial adapter discovery, channel faders, RGB fixture control, master dimmer, blackout, and a GitHub Actions APK build.

## Important hardware note
USB-DMX adapters are not all electrically/protocol compatible. This first version uses Android USB Host plus usb-serial-for-android and sends DMX-style 250000 baud, 8 data bits, no parity, 2 stop bits frames. Adapter-specific break timing and chipset support vary. Test with one fixture disconnected from other equipment first; do not assume every USB-DMX dongle works. Some interfaces (including buffered/proprietary devices) need a dedicated driver/protocol and are not supported by this generic serial implementation.

## Build
Open this repository in Android Studio (Hedgehog or newer), allow Gradle sync, then Build > Build APK(s).

Or push to GitHub: Actions > Android APK > Run workflow. The debug APK is uploaded as an artifact.

## Connect
1. Use a USB-C OTG adapter/hub that supports USB Host mode.
2. Connect the USB-DMX interface.
3. In the app, tap **Scan USB**, select the adapter, then **Connect** and grant USB permission.
4. Set the fixture's DMX start address to match the channel controls.

No network connection is needed for DMX output.