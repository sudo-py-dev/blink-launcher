<div align="center">

<img src="docs/assets/blink-ai-icon.svg" width="112" height="112" alt="Blink AI app icon">

# Blink AI

**An Android home screen that learns which apps you reach for.**

Hold an empty spot on Home, glide to a suggestion, and lift your finger to open it.

[![Build](https://img.shields.io/github/actions/workflow/status/sudo-py-dev/blink-ai/build.yml?branch=main&label=build&logo=github)](https://github.com/sudo-py-dev/blink-ai/actions/workflows/build.yml)
![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)
[![License: proprietary](https://img.shields.io/badge/license-proprietary-lightgrey)](LICENSE)

<sub>No ads · No account · No Internet permission · English and Hebrew</sub>

</div>

---

## ✨ Features

| | |
|---|---|
| 👆 **The Blink gesture** | Hold an empty spot on Home and glide to one of five predicted apps. One touch, nearly eyes-free. |
| 🧠 **Learns on your phone** | Predictions are computed on the device, and an app keeps its spot unless another clearly beats it. |
| 🔍 **Fast search** | Find apps, shortcuts and contacts, even when Hebrew is typed on the English keyboard or the other way around. |
| 🏠 **A full home screen** | Dock, pages, folders, widgets and app shortcuts. Browse the drawer as an A-Z list, a grid or pages. |
| 🎙️ **Voice commands (beta)** | On-device recognition by default. Blink AI can also be your phone's digital assistant. |
| 🎨 **Looks like your phone** | Blink, Google or wallpaper colors, with system, light, dark and black themes. |
| 🌍 **English and Hebrew** | Full right-to-left support. |
| 💾 **Layout backup** | Save your Home arrangement, dock and settings to a file and restore it later. |

## 📋 Requirements

- **Android 12** or later

## 🚀 Get started

> [!NOTE]
> There is no public release yet. To try Blink AI now, build it from source with the
> [developer guide](docs/development.md).

1. Install Blink AI and open it.
2. Follow the prompt to make it your default Home app. You can switch back anytime in Android's
   **Default apps** settings.
3. Swipe up to open the app drawer and search.
4. To try the prediction arc, hold an empty spot on Home and glide to an app before you lift
   your finger.

> [!TIP]
> Learn how to arrange apps, folders and pinned actions in
> [Move icons and pin actions](docs/icon-movement.md).

## 🔒 Privacy

Blink AI does not have Android's Internet permission, so nothing it learns can leave your phone
on its own.

- App predictions and search learning run on the device.
- Optional **Usage access** helps Blink AI learn from apps you open outside it. Contact search
  and voice need their own permissions, and search still works without them.
- Voice uses on-device recognition by default. If you choose your phone's speech provider or
  use Android's assistant integration, that provider may process audio online.
- Web search, maps and messages open in other apps, which have their own privacy settings.
- A layout backup shows which apps you use and your folder names, so only share it if you mean
  to. It leaves out widgets, launch history and the learned model.

[Privacy policy](docs/privacy-policy.md) ·
[How prediction, search and voice work](docs/on-device-intelligence.md)

## 🤝 Help and feedback

- 🐛 **[Report a bug or suggest a feature](https://github.com/sudo-py-dev/blink-ai/issues/new)**.
  Blink AI keeps crash reports in **Settings → Bug reports**, where you can review one before
  you share it.
- 🔐 **[Report a security issue](SECURITY.md)** privately, not in a public issue.

## 🛠️ For developers

Blink AI is written in Kotlin with Jetpack Compose. To build and install it on a connected phone
(JDK 17 and the Android SDK required):

```bash
./gradlew installDebug
```

- [Developer guide](docs/development.md): build, test, modules and signing
- [Architecture and validation](docs/architecture.md)
- [Changelog](CHANGELOG.md)

## 📄 License

Blink AI is proprietary software. See [LICENSE](LICENSE). Third-party components keep their own
licenses.
