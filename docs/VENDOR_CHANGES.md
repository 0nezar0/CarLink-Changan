# CarLink changes in the engine (legacy branch)

This branch is built on DiPlay-Legacy-Android 0.4.25. CarLink's own code is `com.carlink.legacy`
(`common/src/main/java/com/carlink/legacy`). It changes engine code only at the places below, each
marked `CarLink` in the source.

| Where | Change | Why |
|---|---|---|
| `shared` `AirPlayDisplaySettings.WIDTH_PHYSICAL_MM_STEP` | 50 → 5 mm, as in current DiPlay | At 50 mm CarLink's Small (220) and Medium (180) both became 200 mm |
| `shared` `MicrophoneUplink`, `CarLinkMicrophone` | PCM hook before a frame is sent | Microphone level for CarPlay |
| `autoreceiver` `MicRecorder.microphonePcm` | Same hook | Microphone level for Android Auto |
| `autoreceiver` `AapMediaSession.kt` (`onAaPlaybackStatusFromPhone`, `onAaMediaMetadataFromPhone`, `lastLoggedPlayState`), `// CarLink` | `[PHONE_PLAY]` lines: the phone's play state when it changes, with the position, and that the song changed (never its name) | After Next the song can stop; the log did not say when the phone itself paused. Log only. As main 690e45569. |
| `autoreceiver` `CommManager.kt` (`sendKey` routing, `CAR_KEYS_SOURCE`), `// CarLink` | A media key whose source is `carlink-car-keys` goes through media-key routing Never; every other source is still dropped with Never, and Auto and Always are unchanged | Once the wheel keys go through `sendKey`, Never would drop the wheel's Next, Previous and play/pause. As main d4d105957. |
| `autoreceiver` `CommManager.kt` (`sendKey` drop lines), `// CarLink` | The two lines for a key edge that is not sent (routing, debounce) are logged at info instead of verbose | Verbose is off by default, so the diagnostic log showed only the edges that were sent and could not show a second copy being dropped. Log only. |
| `autoreceiver` `App.ensureReceiver` | Starts the receiver in a running process | The first Android Auto start no longer needs an app restart |
| `autoreceiver` `DiAutoReceiver.startSelf` | Starts the receiver's own Self Mode | Home's "Run Android Auto on this screen" |
| `autoreceiver` `UsbAttachedActivity`, `AapService` (`ACTION_CHECK_USB`), `AapUsbConnection.startChosen` | Without USB permission the service asks for the chosen device and goes on after the answer | CarLink opens this screen itself, so Android has granted nothing, and "Cannot open device" was all that happened |
| `autoreceiver` `WifiDirectManager`, `P2pRestartPolicy` | Wi-Fi Direct going off and on: longer waits between restarts, fewer log lines | 1026 restarts in four minutes in a car log |
| `autoreceiver` `VideoKeyframeScanner.isKeyframe` | Scans the whole access unit and checks each NAL header's validity (open-headunit 228a0402) | A keyframe past the first few NAL headers, or next to an invalid header, was missed, so the picture broke up until the next keyframe |
| `common` `AirPlayPersistence.loadDebugLogsEnabled` | Default false, as the main edition | A fresh install keeps no diagnostic log unless the driver turns it on |
| `common` `DiPlayUpdateClient.carlinkFetch` | Public read-text over the engine's legacy-TLS stack (host still checked by `isApprovedHost`) | Lite's in-app updater lists its own `lite-<n>` releases without a second HTTP client |
| `common` `res/values*/update_strings.xml`, `update_availability.xml`; `DiPlayUpdateDialogs`, `DiPlayUpdater`, `DiPlayActivity`, `DiPlayDiagnosticsSections` updater texts | The engine's name and updater wording | CarLinkBox Lite and the main edition's updater texts in all 11 CarLink languages |
| `common` `DiPlayUpdater` timeout link and signing error; `DiPlayApkInstaller` clip label and fallback file name | The engine's release page and name | Lite's own download page and CarLinkBox Lite |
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
| `common`, `autoreceiver`: `res/values*/` texts | "DiPlay", "DiAuto", "Open Headunit" | "CarLinkBox Lite" in every text a driver can read. Credits and licence texts keep the project names. |
| `CarPlayHostAirPlaySetup.kt` (iAP2 `name`, `label`, AirPlay `deviceName`) | "DiPlay" | "CarLinkBox Lite": the name the iPhone shows. Device ID, host name and serial number are unchanged, so a pairing stays the same accessory. |
| `openheadunit/utils/Settings.kt` (`vehicleDisplayName` default) | "DiAuto" | "CarLinkBox Lite": the name Android Auto shows. |
| `DiPlaySessionService.kt`, `NavigationWidget.kt`, `AapForeground.kt`, `DummyVpnService.kt` | Engine names in notifications | "CarLinkBox Lite". |
| Both `DiagnosticExportStore.kt`, `DiPlayDiagnostics.kt`, `DiagnosticsFragment.kt`, `BluetoothDiagnosticActivity.kt` | Reports in `Downloads/DiPlay` and `Downloads/DiAuto` | `Downloads/CarLinkBox Lite`. |
| Both DiagnosticExportStore.kt, DiPlayDiagnostics.kt, DiagnosticsFragment.kt, BluetoothDiagnosticActivity.kt, diagnostic resource strings, // CarLink | Downloads/CarLink Box | Downloads/CarLinkBox Lite. Reports and the texts naming their location use Lite's own folder; previously exported reports remain untouched. |
| `res/values*/themes.xml`, `autoreceiver` `diauto.xml` colours | Blue DiPlay palette | CarLinkBox Lite graphite with the green accent of this edition. |
| `openheadunit/utils/AutomaticDensity.kt` (new), `HeadUnitScreenConfig.getDensityDpi` (Automatic branch), `ServiceDiscoveryResponse.kt` (one log line) | The device's own density | Lowered to keep at least 748x450 dp, and sized like a car screen on a phone, so Android Auto shows the map and the media card together (open-headunit #1108). A typed DPI is announced as is. |
| `DiPlayApplication.onCreate` (one line), `CarPlayHostActivity.applySavedNightMode` (new) | - | CarLink's floating button over the projection: installed for the process, and day/night applied to the running CarPlay session. |
| `common/AndroidManifest.xml`, `aa_touch_injector.xml`, `CarPlayHostActivity.showDiPlayHome`, `onResume` | - | The engine's and the receiver's own Home, settings and first-run screens are no longer reachable: `DiPlayActivity` is not exported, the receiver's `MainActivity` is an alias of CarLink's screen. |
| `CarPlayHostActivity.hostGestures`, `AapProjectionActivity.showExitDialog` / `exitMenu` (new) | - | The menu gesture and Back open CarLink's panel instead of the engines' menus. |
| `raw/ic_car_home.png` (was a car maker's logo), `ic_stat_aa`, `ic_diplay_notification`, `ic_launcher_round` | - | CarLinkBox Lite's icon in the notifications and as the round icon. |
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

## BYD support removed

The owner's car is a Changan, and BYD support is not wanted in Lite. The owner asked for
everything related to BYD cars to be removed, so BYD-only engine files were deleted and the BYD
branches of shared engine files were cut. Shared paths (CarPlay, Android Auto, hotspot, Wi-Fi
Direct, USB/Bluetooth dongle, ADB, the centre map card and launcher maps) keep their behaviour.

| Where | Change | Why |
|---|---|---|
| `shared` `hud/Byd*` (navigation outputs, HUD bridge, standalone HUD, cluster outputs, vehicle probe, battery, wheel speed, parked state, ADB access, call keys), `DiLink3ClusterModeSession`, `DiLink3ClusterRecoveryJournal`, `NavigationOutputWorker`, `OemClusterHoldSession`, `CarPlayCallKeyPolicy`, `CarPlayCallWrites`, `CarPlayCallWatchOwnership`, `ClusterTurnGuidance` | Deleted, with their tests | BYD HUD, cluster and vehicle-data code |
| `shared` `hud/BydHudRouteState`, `hud/BydManeuverCodes` | Renamed `RouteGuidanceState`, `HudManeuverCodes`; `ClusterSongState` moved out of `BydClusterSong` | The navigation widget (`CarPlayGlance`) reads them |
| `shared` `network/WifiScanPause`, `WifiScanPauseSession` | Deleted | Paused Wi-Fi scans on BYD DiLink 3 (Android 10) through the BYD ADB shell |
| `shared` `assets/byd-hud-icons`, `BYD_HUD_ICONS_NOTICE.md` | Deleted | BYD HUD icons |
| `shared` `orchestration/CarPlayController`, `WirelessCarPlayConnection` | Removed the BYD navigation output and Wi-Fi scan pause calls | Callers of the deleted code |
| `shared` `airplay/CarPlayMediaButton` | Removed BYD key codes 353, 331, 304, 312, 327, 328 | BYD steering-wheel key codes; Changan uses the standard media and voice keys |
| `shared` `AndroidManifest.xml` | Removed the `com.byd.*` and `com.ts.car.someip.service` queries | Only BYD services were looked up |
| `autoreceiver` `hud/Byd*`, `DiLink51ClusterMonitor`, `ClusterMapScreen`, `ClusterMapConfig`, `ClusterTurnCardView`, `ClusterActivityState`, `DashboardGuidance`, `LatestNavigationOutput`, `protocol/messages/ClusterDisplayServices`, `utils/BydFullscreen`, `com/byd/spi/ipc/cursor/BinderCursor.java` | Deleted | BYD HUD, dashboard map and fullscreen code, and the BYD binder library |
| `autoreceiver` `AapNavigation`, `AapService`, `AapProtocolCoordinator`, `AapTransport`, `AapMessageHandlerType`, `AapProjectionActivity`, `ServiceDiscoveryResponse`, `MainActivity`, `SettingsFragment`, `Settings` | Removed the BYD navigation, dashboard map stream and fullscreen hooks, and the BYD dashboard settings | Callers of the deleted code; the dashboard stream was only declared for the BYD cluster |
| `autoreceiver` `KeyCode` | Removed the BYD voice long-press (312) mapping | BYD framework key code, gated to BYD |
| `autoreceiver` `ProjectionRendererPolicy`, `Settings.musicViaBluetooth` | Removed the DiLink 5.1 defaults | BYD model check; other models keep the same default |
| `autoreceiver` `DiagnosticReport` | Removed the BYD vehicle interface inventory | BYD vehicle probe |
| `autoreceiver` `ConnectionSetupFragment`, `SettingsFragment` | Removed the `com.byd.carsettings` workaround before opening Wi-Fi settings | Only ran when BYD's settings handled the intent |
| `autoreceiver` `AboutFragment` | Removed "for BYD DiLink" and "or BYD" from the About text | BYD wording |
| `autoreceiver` `AndroidManifest.xml` | Removed the BYD and SOME/IP queries | Only BYD services were looked up |
| `common` `BydVehicleSettingsBackend`, `DiLink4ClusterDisplay`, `DiLink51ClusterLayout`, `DiLink51ClusterMonitor`, `AdbClusterActivity`, `AdbClusterRouter`, `ClusterMapPresentation`, `ClusterActivityState`, `ClusterTurnCardView`, `ClusterVideoTexture`, `ClusterSafeAreaPreviewFrame`, `CarPlayCallKeys`, `DiPlayVehicleDataControls`, `assets/car_brands/byd.png` | Deleted, with their tests | BYD cluster displays, vehicle data and call keys |
| `common` `CarPlayHostCluster` | No longer shows a cluster presentation; the cluster stream is only copied to the centre card and launcher maps | The presentations were on BYD cluster displays |
| `common` `CarPlayHostActivity.clusterDisplayConfig` | Always requests the virtual 1280x720 stream when the cluster map is on | The physical-display branches matched BYD cluster displays only |
| `common` `CarPlayHostSession`, `CarPlayHostAirPlaySetup`, `CarPlayVideo`, `CarPlayHostActivity`, `WheelKeyService`, `CarPlayMediaKeys`, `DiPlaySessionService` | Removed BYD battery, wheel speed, parked-state, call-key and dashboard-note hooks | They read BYD vehicle data or BYD keys, and were off by default |
| `common` `CarHotspotSetup` | Removed `isBydHeadUnit`; direct hotspot no longer excludes BYD | BYD detection; on non-BYD units the result is unchanged |
| `common` `AirPlayPersistence` | Default OEM label "BYD" → "CarLink"; navigation stream default no longer 14 on BYD; cluster content default no longer depends on ADB cluster | BYD defaults |
| `common` `HomeScreenMonitor` | Usage-access check moved here from `DiLink51ClusterMonitor`; removed BYD launcher packages | The check is generic and the centre card uses it |
| `common` `DiPlayActivity`, `DiPlaySettingsPages`, `DiPlayNavigationSections`, `DiPlayHotspotControls`, `DiPlayConnectionSections`, `DiPlayPermissions`, `DiPlayDiagnosticReport`, `DiPlayWheelKeyControls`, `LocalizedOptions` | Removed the BYD navigation, vehicle data, BYD ADB, cluster display and cluster access screens | BYD-only settings of the engine screens |
| `common` `AndroidManifest.xml` | Removed `AdbClusterActivity` and the `com.byd.carsettings` query | BYD cluster activity |
| `mobile` debug manifest, `mobile/multidex-config.pro` | Removed the BYD HUD demo, its receiver and permission, and the BYD song tool keep rules | BYD debug tools |
| `common` `CarBrandPresets` | Removed the BYD preset (its `byd.png` was deleted above) | BYD brand icon and "BYD" OEM label |
| `common`, `autoreceiver` strings | Deleted unused BYD strings (`byd_*`, `settings_byd_navigation_unavailable`, vehicle-data, cluster-song, ADB-cluster and dashboard-call strings, `cluster_map_description`, `native_ap_transport_local_hotspot_hint`); dropped the BYD wording from `wheel_joystick_description`, `wheel_map_zoom_description` and `settings_gesture_fingers_hint` | Leftovers of the removed BYD screens; the wheel descriptions are still shown by Lite |
| `common` `WheelKeyService`, `DiPlayWheelKeyControls` | Removed the BYD wheel joystick and dashboard map zoom roles and their settings; kept the assigned Siri key, key learning and press/release tracking | The owner asked for BYD removal; saved removed settings are ignored, and generic media keys and the OK-key setting are unchanged |
| `autoreceiver` `AutomaticDensity.loadSavedSize` (new), `ServiceDiscoveryResponse.makeProto` (one call) | The size set by the last CarLink screen that opened | Every Android Auto connection reads the interface size saved in CarLink's settings, including a cable or a phone that reconnects by itself |
| `autoreceiver` `AutomaticDensity.of` | Medium was the device density (sharp screens 135 % of the car-screen density) | The main app's percentages of the automatic density: Small 100, Medium 135, Large 165, Extra large 200. Head units under 280 dpi now show Medium about a third larger, as in the main app; Small keeps the old look |
| `common` `CarPlayHostAirPlaySetup.createAirPlayConfigInternal` | The width read when the host opened | The host stays alive between connections, so each new CarPlay connection reads the size saved in CarLink's settings |
| `common` `DiPlayUpdateDialogs` | Drawing helpers, dividers, progress steps and icons map their colours to CarLink's palette | Update dialogs match CarLink's dark green screens and the driver's chosen appearance, with the same sizes and layout |
| `common` `DiPlayUpdateDialogs` (`dp`, `text`, button text, emblem and download icon sizes, dialog width) | Full-size dialogs, up to 590 dp wide | Spacing and text at 78 %, button text 14 sp, icons 60 and 62 dp, width up to 514 dp, so update dialogs are as compact as CarLink's other popups on a 720-px-high screen |
| `common` `CarPlayHostAirPlaySetup.createRuntimeConfigInternal` (`availableCurrentMilliAmps`), `// CarLink` | The current chosen in Settings > Connection > Advanced > iPhone charging over USB (normal 2400, reduced 1500, low 500 mA); 2400 when never chosen | The main edition offers the charging current; Lite always announced 2400 mA |
| `common` `LegacyCarPlayBoxManager` (optional `appContext`, box settings and software version frames), `// CarLink` | Keeps the AutoKit box version, model, hardware version and type in `AutoKitBoxInfo` | Settings > AutoKit > Box information can show what the box sent at its last connection, as in the main edition |
| `autoreceiver` `AutomaticDensity.overridePercent` (`// CarLink`) | Always reloaded direct Android Auto's saved `aa_size` | Keeps an AI Box session's custom size percent across reconnects without altering direct Android Auto's saved size |
| `common` `CarPlayHostAirPlaySetup.loadAirPlayIcon`, `// CarLink` | Uses the bundled Changan logo when the selected car is Changan and no icon was saved | Shows the car brand automatically in direct CarPlay while preserving manual icons |
| `common` `CarPlayHostAirPlaySetup.loadAirPlayIcon`, `DiPlayActivity.carButtonControls`, `CarPlayHostSettingsSections.updateAirPlayIconPreview`, `// CarLink` | Gives the image chosen in Settings > Car the highest priority and shows the effective icon in previews | Lets the driver use a personal car image without stretching it |
