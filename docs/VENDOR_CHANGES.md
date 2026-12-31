# CarLink changes in the engine (legacy branch)

This branch is built on DiPlay-Legacy-Android 0.4.25. CarLink's own code is `com.carlink.legacy`
(`common/src/main/java/com/carlink/legacy`). It changes engine code only at the places below, each
marked `CarLink` in the source.

| Where | Change | Why |
|---|---|---|
| `shared` `AirPlayDisplaySettings.WIDTH_PHYSICAL_MM_STEP` | 50 → 5 mm, as in current DiPlay | At 50 mm CarLink's Small (220) and Medium (180) both became 200 mm |
| `shared` `MicrophoneUplink`, `CarLinkMicrophone` | PCM hook before a frame is sent | Microphone level for CarPlay |
| `autoreceiver` `MicRecorder.microphonePcm` | Same hook | Microphone level for Android Auto |
| `autoreceiver` `App.ensureReceiver` | Starts the receiver in a running process | The first Android Auto start no longer needs an app restart |
| `autoreceiver` `DiAutoReceiver.startSelf` | Starts the receiver's own Self Mode | Home's "Run Android Auto on this screen" |
| `autoreceiver` `UsbAttachedActivity`, `AapService` (`ACTION_CHECK_USB`), `AapUsbConnection.startChosen` | Without USB permission the service asks for the chosen device and goes on after the answer | CarLink opens this screen itself, so Android has granted nothing, and "Cannot open device" was all that happened |
| `autoreceiver` `WifiDirectManager`, `P2pRestartPolicy` | Wi-Fi Direct going off and on: longer waits between restarts, fewer log lines | 1026 restarts in four minutes in a car log |
| `autoreceiver` `VideoKeyframeScanner.isKeyframe` | Scans the whole access unit and checks each NAL header's validity (open-headunit 228a0402) | A keyframe past the first few NAL headers, or next to an invalid header, was missed, so the picture broke up until the next keyframe |
| `common` `AirPlayPersistence.loadDebugLogsEnabled` | Default false, as the main edition | A fresh install keeps no diagnostic log unless the driver turns it on |
| `common` `CarPlayHostActivity` | Home and Settings, and missing CarPlay files, open CarLink; microphone level applied | The driver sees one app |
| `common` `BootReceiver`, `UsbDeviceAutoLaunchReceiver`, `WifiForegroundTrigger`, `NavigationWidget`, `CarPlayHostVideoLayout`, `FloatingDotOverlay`, `CarPlayHostSessionListener` | Open `CarLinkLegacyActivity` instead of `DiPlayActivity` | Same |
| `common` `UsbDeviceAutoLaunchReceiver` | A plugged-in phone opens CarLink while "Connect when plugged in" is on | That setting had no effect with CarLink closed |
| `common` `DiPlayBluetoothControls`, `DiPlayHotspotControls` | Helpers are `Context` extensions | Used by CarLink's iPhone and hotspot dialogs |

## Settings

`LegacySettingsPrefs` reads and writes the engine's own preferences, so a setting shows what the next
session uses. `LegacySessionSettings` writes the per-connection values (wireless way, sound buffer,
location, microphone, and the Android Auto receiver's settings) before each start.

Not offered, because this engine has nothing behind them: the AI Box picture guard, the AI
Box's CarPlay size and levels (a box runs Android Auto here), a screen type (the layout follows the size),
and a +6 dB playback level (stream volume stops at 150 %).

## App name, colours and icon

| File | Upstream | CarLink |
|---|---|---|
| `common`, `autoreceiver`: `res/values*/` texts | "DiPlay", "DiAuto", "Open Headunit" | "CarLink Box" in every text a driver can read. Credits, licence texts and the engine's own updater keep the original project names. |
| `CarPlayHostAirPlaySetup.kt` (iAP2 `name`, `label`, AirPlay `deviceName`) | "DiPlay" | "CarLink Box": the name the iPhone shows. Device ID, host name and serial number are unchanged, so a pairing stays the same accessory. |
| `openheadunit/utils/Settings.kt` (`vehicleDisplayName` default) | "DiAuto" | "CarLink Box": the name Android Auto shows. |
| `DiPlaySessionService.kt`, `NavigationWidget.kt`, `AapForeground.kt`, `DummyVpnService.kt` | Engine names in notifications | "CarLink Box". |
| Both `DiagnosticExportStore.kt`, `DiPlayDiagnostics.kt`, `DiagnosticsFragment.kt`, `BluetoothDiagnosticActivity.kt` | Reports in `Downloads/DiPlay` and `Downloads/DiAuto` | `Downloads/CarLink Box`. |
| `res/values*/themes.xml`, `autoreceiver` `diauto.xml` colours | Blue DiPlay palette | CarLink Box graphite with the green accent of this edition. |
| `openheadunit/utils/AutomaticDensity.kt` (new), `HeadUnitScreenConfig.getDensityDpi` (Automatic branch), `ServiceDiscoveryResponse.kt` (one log line) | The device's own density | Lowered to keep at least 748x450 dp, and sized like a car screen on a phone, so Android Auto shows the map and the media card together (open-headunit #1108). A typed DPI is announced as is. |
| `DiPlayApplication.onCreate` (one line), `CarPlayHostActivity.applySavedNightMode` (new) | - | CarLink's floating button over the projection: installed for the process, and day/night applied to the running CarPlay session. |
| `common/AndroidManifest.xml`, `aa_touch_injector.xml`, `CarPlayHostActivity.showDiPlayHome`, `onResume` | - | The engine's and the receiver's own Home, settings and first-run screens are no longer reachable: `DiPlayActivity` is not exported, the receiver's `MainActivity` is an alias of CarLink's screen. |
| `CarPlayHostActivity.hostGestures`, `AapProjectionActivity.showExitDialog` / `exitMenu` (new) | - | The menu gesture and Back open CarLink's panel instead of the engines' menus. |
| `raw/ic_car_home.png` (was a car maker's logo), `ic_stat_aa`, `ic_diplay_notification`, `ic_launcher_round` | - | CarLink Box's icon in the notifications and as the round icon. |
| `AutomaticDensity.sizeFactor`, `HeadUnitScreenConfig.automaticDensityDpi`, `CarPlayHostActivity.reconnectWithSavedSize` (new) | - | The interface size chosen in CarLink's Settings or floating panel. |
| `CarPlayBackgroundSession.active` (setter) | - | Tells CarLink when the CarPlay session begins and ends, for "Connected for" and the phones' records in Diagnostics. |
| `AapProjectionActivity.waiting`, `overlayState` (setter), `OverlayState` (public) | - | The wait for Android Auto's picture, and for a lost link to come back, looks like CarLink's Home; the receiver's loading overlay still decides when it shows. |
| `CarPlayHostActivity.buildContentView`, `CarPlayHostConnectionPanel` (`carLink` hook) | - | The wait for CarPlay looks like CarLink's Home; the engine's panel is covered, its Retry and Wi-Fi reset are pressed from CarLink's buttons. |
| `CarPlayHostActivity.reconnectAfterLoss` | - | Tells CarLink why a CarPlay attempt failed, for the phones' records in Diagnostics. |
| `PhoneClassifier.classify` (`hasFileTransferInterface`, new) | - | An Android phone of a maker missing from the list is recognised by its MTP or PTP interface, as in modern CarLink. |
| `CarLinkVideoStrain` (new), `media/VideoDecoder.kt` (one call), `decoder/VideoDecoder.onStrain` (new), `AirPlayPersistence.loadDirectSurfaceView` | - | Lite mode: CarLink hears that a video decoder fell behind, and draws CarPlay straight to the screen while Lite mode is in effect. |
| `AapProjectionActivity.turned`, `onConfigurationChanged`, `TurnedPicture` (new), `HeadUnitScreenConfig.init` (cached size) | CarLink 1.1.2 | A phone turned during Android Auto reconnects in the new orientation instead of showing a distorted picture; the other orientation's remembered size is not used again. |
| `AapControl.kt` (two log lines), `AppLog.format` | - | A release build has no getters for protobuf to print a message with, so whole messages are never logged, and a value that cannot be printed no longer ends the connection. |
| `DiAutoReceiver.startAgain` (new) | - | Wireless Android Auto can start again after it was ended on the phone, without restarting the receiver's service. |
| `media/CarLinkPhoneMusic` (new), `CarPlayController` (two calls), `CarPlayHostSessionListener.onVideoFrameRendered` | - | "Resume music after reconnecting" for the iPhone: its play state and the session's first picture. |
| `aap/PhoneMusic` (new), `AapMediaPlayback`, `AapControl.voiceSessionNotification`, `decoder/VideoDecoder` (one call each path) | - | The same for Android Auto, and "Resume music after Google Assistant". |
| `ExistingWifiManager.preferWired` (new), `LegacyExistingWifi.stationLink` | A wired network only while Wi-Fi is off | "Over a wired network (Ethernet)": the wired network goes first although Wi-Fi is on. |
| `DiAutoReceiver.quietPermission` (new), `aap/AapUsbConnection.requestUsbPermission` | Always Android's USB question | An AI Box can get its permission through the head unit's ADB, once the driver allowed that in Settings; otherwise Android's question as before. |
| `CarPlayBonjour.startSystemNsd` / `startInterfaceMdns` (split out of `start`), `systemNsdSilent` (new) | Only Android's own NSD on Android 5 to 9 | Where Android never registers the service, the bundled mDNS announces CarPlay. |
| `AapService.running` (new) | - | CarLink ends a receiver that is up without a phone before CarPlay or a box starts. |
| `AapUsbConnection.watchForPermission` (new) | - | A USB permission that comes without an answer to the question is used. |
| `UsbDeviceAutoLaunchReceiver.openCarLinkForPhone` | - | Shared with `UsbPhoneAttachedActivity`; one phone opens CarLink once. |
| `connection/ListenerReopen` (new), `NativeAaHandshakeManager.start` | One Bluetooth listener; its loss was only logged | The Android Auto listener is opened again when the head unit drops it. |
| `aap/HeadUnitServerProbePolicy` (new, from the official app), `AapWirelessConnection.probeHeadUnitServer`, `NetworkDiscovery` (`headUnitServerOnly`), `Settings.carlinkHeadUnitServerProbe`, `AapService` (`ACTION_START_WIRELESS`) | Native Android Auto never looks for a server | Native wireless also makes one sweep for the phone's head unit server (5277); whichever arrives first carries the session. |
| `AapTransport.handshake` (version request) | Three requests on every link | One over the network, waiting the whole time: the phone's head unit server stops answering after a duplicate. USB keeps three. |
| `CommManager.destroy` | Cancelled its scope for good | Only the work in flight ends, so a later session still closes its socket and says goodbye. |
| `connection/UsedAccessoryReset` (new), `AapUsbConnection.connectAccessory` / `resetAndConnect` / `onHandshakeFailed`, `CommManager.takeUsbHandshakeFailure`, `DiAutoReceiver.resetUsbPort`, `LegacyUsbHostCompat.resetDevice` (overload), `UsbPortReset` (new) | A second accessory switch after two failed handshakes, which was never reached | An accessory left in an ended session has its port reset, so a phone or AI Box connects again without being unplugged. |
