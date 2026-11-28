# Security Policy

Nouri is a privacy-first, local-only Android food diary. Security and privacy reports are very welcome.

## Supported versions

| Version | Supported |
|---|---|
| 1.0.x (latest release) | ✅ |
| < 1.0 (phase pre-releases) | ❌ |

## Reporting a vulnerability

**Please do not open a public issue, discussion, or pull request for security problems.**

Report privately through GitHub instead:

1. Go to the repository's **Security** tab.
2. Click **Report a vulnerability** (GitHub Private Vulnerability Reporting).
3. Describe the issue, the affected version or commit, and the steps to reproduce. A minimal proof of concept is enough. Please don't attach real personal diary data.

What to expect:

- **Acknowledgement** within 7 days.
- **Initial assessment** within 14 days.
- A fix or mitigation for confirmed issues, released as soon as practical. You'll be credited in the release notes unless you'd rather stay anonymous.

## Scope

In scope:
- The Android app source in this repository (`app/`), including data storage, the backup/restore format (ZIP v3 / JSON), exported components, network clients, and the Android Keystore BYOK key vault.
- Build and supply-chain configuration (Gradle, wrapper, dependencies).

Out of scope:
- Third-party services the user chooses to connect (Google Gemini, OpenAI, Anthropic, Open Food Facts, OpenStreetMap tiles, Google Drive, Health Connect). Report those to the vendor.
- Attacks that require a rooted or compromised device, or physical access to an unlocked phone.
- Leaks of an API key the user pasted into another app or shared themselves.

## Handling secrets

This project ships **no** API keys, tokens or signing material. AI features are bring-your-own-key: each user's key is encrypted on their device with an Android Keystore AES-256-GCM key and never leaves the device, except in direct HTTPS calls to the provider the user chose.

If you think you've found a committed secret, report it privately as described above.
