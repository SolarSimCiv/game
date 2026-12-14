# Dedicated server operators, personal sandbox cheats and offline accounts

## Operating modes

The `server.account_mode` setting controls admission.

- `online` (recommended for internet-facing servers): every player signs in with a Not a Glitch (NAG) account. NAG usernames are unique. The server verifies the NAG token and associates permissions with the immutable NAG account ID, not a client-supplied name.
- `offline` with `server.offline_registration: true` (default): every player registers a local username and a password on their first connection; returning players must enter the same password. The password is never sent as plaintext in chat or written to the server settings.
- `offline` with `server.offline_registration: false`: legacy unauthenticated dedicated offline access, suitable **only for trusted private networks**. Players on this mode cannot become operators because their identity cannot be trusted.

Offline local accounts live in `<dataDir>/offline-accounts.properties`. This file stores PBKDF2-HMAC-SHA256 salted password hashes (210,000 iterations) and not the passwords. Five failed logins temporarily lock that username for 15 minutes. Usernames are case-insensitively unique on the server and must be 3–24 ASCII letters, digits or underscores. Offline accounts never turn into NAG accounts and never inherit NAG roles. Preserve the file with the saved galaxy on updates.

When registering, the game presents a masked password entry field and confirmation. A public/private key challenge wraps the password for the connection, without placing it in network chat messages. For internet-hosted offline servers, TLS/transport encryption remains strongly recommended.

**0.8.8c5 updates the multiplayer protocol to version 63.** Older clients must update to connect to 0.8.8c5 servers.

## Operators

In the dedicated server's **trusted local console** (or the local admin panel's trusted command input), while the intended player is signed in and connected:

```text
/op <username>
/deop <username>
/ops
```

`/op` resolves the connected verified NAG username (or local authenticated offline username) and stores a durable identity-based permission in `<dataDir>/operators.txt`. It never trusts a different username claimed by a player, nor an offline account pretending to be a NAG account. `/deop` also disables an active operator's cheats immediately. Revoke saved operators by username from the trusted console when the account is not online, or remove their entry in the file with the server stopped.

## Per-player cheats

Being an operator **does not automatically activate cheats**. An operator types these commands into **their own multiplayer chat**:

```text
/cheats on
/cheats off
/sandbox help
/sandbox resources credits 1000
/sandbox resources science 50
```

Cheats are off at every new connection, including when the operator account was previously granted permissions. The resource command is validated on the authoritative dedicated host and changes only the operator's **own VS civilization**, and not another player's civilization. Amounts are positive integers capped at 1,000,000 per command. No command changes the shared co-op civilization; support for shared co-op sandbox editing would require an explicit separate rule.

The map's public territories and private orbital visibility are unaffected by operator status. Administrative status does not bypass exploration privacy.

## Live galaxy map and update checking

The dedicated relay remains on 47620 and the read-only map on 47619 by default. See `server/MAP.md` for NAG OAuth and HTTPS setup.

Windows startup checks `https://solarsim.fun/api/updates/latest` before launching the game and offers a link to the official download. It always allows offline play; it never silently executes or installs downloaded code.

The standalone (sideloaded) Android build performs an optional HTTPS update check and links to its GitHub release page. **Google Play variants do not include this update prompt**; the Play Store remains responsible for updates.
