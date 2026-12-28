<h1 align="center">Puffy: your desk companion</h1>

<p align="center">Turn a spare Android phone into a second screen for your Windows PC, with a little dog who lives in it.</p>

<p align="center">
<a href="LICENSE"><img alt="Licence: MIT" src="https://img.shields.io/badge/licence-MIT-blue"></a>
<img alt="Android 8 or newer" src="https://img.shields.io/badge/Android-8%2B-3ddc84">
<img alt="Windows 10 and 11" src="https://img.shields.io/badge/Windows-10%20%7C%2011-0078d4">
</p>

<p align="center"><b>If you like Puffy, please give this repository a ⭐. It helps other people find it.</b></p>

<p align="center"><img src="docs/home.png" width="260" alt="Home screen"> <img src="docs/cockpit.png" width="260" alt="Focus timer and PC stats"></p>

## What it does
- **Home:** clock, live weather with day and night skies, tasks, meetings and water reminders
- **Deck:** buttons that open apps and sites, control volume and music, run shortcuts and close windows
- **Discover:** news, AI news, free games and cricket scores
- **Claude Code:** see what it is doing and answer it from your phone
- **Cockpit:** focus timer with your PC's memory, processor, graphics and disk
- **Puffy:** a dog that reacts to your day, plays with a ball and takes treats
- **Gaming edge lights** that change design

Everything runs on **your** PC, phone and Wi-Fi. No account, no server.

## You need
- Windows 10 or 11
- An Android phone, version 8 or newer (tested on Android 10)
- Both on the same home Wi-Fi

## Set up
### 1. PC
Download the code (green **Code** button, then **Download ZIP**) and unzip it, or:
```
git clone https://github.com/Project-withShivam/desk-companion.git
```
Double-click **setup.cmd** and answer the questions. It asks before every change to Windows. If there is no
ready-made download on the [Releases](https://github.com/Project-withShivam/desk-companion/releases) page,
it offers to install the free .NET 10 SDK and builds the app for you.

### 2. Phone
Download **Puffy.apk** from [Releases](https://github.com/Project-withShivam/desk-companion/releases), open it
on the phone and allow the install. If there is no APK there yet, see [Build it yourself](#build-it-yourself).

### 3. Pair
In the Puffy window on the PC press **Pair a phone**, then press **Scan QR code** on the phone.

## Optional extras
| Feature | What to do |
|---|---|
| Weather | Type your city in the phone's Settings. No key needed. |
| Live cricket | Get your own free key at cricketdata.org, then press **Cricket key…** on the PC. |
| Claude Code | Press **Install hooks** on the PC. It shows the file it changes and asks first. |
| Stop the phone closing it | In Puffy's Settings press **Open battery settings** and turn optimisation off. |

## Phone cannot find the PC?
- Both must be on the same Wi-Fi, not a guest network.
- Windows must mark that network **Private** (run setup again).
- Turn off "AP isolation" on your router if it has it.

## Safety
**A paired phone can control your PC.** Read [SECURITY.md](SECURITY.md). The PC app is not code-signed, so
Windows may warn you the first time. To remove everything, run **uninstall.cmd**.

## Build it yourself
Needs the .NET 10 SDK for the PC, and JDK 17 plus the Android SDK for the phone.
```
dotnet test windows/Orbit.Tests
dotnet publish windows/Orbit.Tray -c Release -r win-x64 --self-contained -o out
cd android
./gradlew assembleRelease
```
The APK is in `android/app/build/outputs/apk/release`. Without your own signing key it uses Android's debug
key. The code still uses the project's first name, Orbit, in file names.

## Licence
[MIT](LICENSE): use it, change it and share it, keeping the credit. Other people's work is listed in
[THIRD-PARTY.md](THIRD-PARTY.md). News comes from Google News feeds, which are for personal,
non-commercial use.

<p align="center"><b>Enjoying it? Leave a ⭐</b></p>
