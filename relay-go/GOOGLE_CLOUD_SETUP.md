# Run the SolarSim relay on a free Google Cloud server

This takes about 15 minutes, once. Afterwards the relay runs by itself, even after the server restarts,
and players on any network can join each other's games.

You need a Google account and a payment card. Google asks for the card to check you're a real person.
The setup below stays inside Google's free tier: one small e2-micro server in a free region.

---

## 1. Create the server

1. Go to **console.cloud.google.com** and sign in. Accept the terms, then create a project (any name, e.g. `solarsim`).
   If it asks you to set up billing, add your card. The free tier still applies.
2. In the search bar at the top, type **VM instances** and open it. If asked, click **Enable** for the Compute Engine API (this takes a minute).
3. Click **Create instance** and set:
   - **Name:** `solarsim-relay`
   - **Region:** **us-central1 (Iowa)**, **us-west1 (Oregon)** or **us-east1 (South Carolina)**. Only these are free.
   - **Machine type:** series **E2**, then **e2-micro**
   - **Boot disk:** click **Change**, choose **Debian 12**, disk type **Standard persistent disk**, size **10 GB**, then **Select**
   - Leave everything else as it is.
4. Click **Create**. The price estimate on the side may show a monthly cost; the free tier takes it off your bill.

## 2. Open the relay's ports

1. In the top search bar type **Firewall** and open **Firewall policies** (under VPC network).
2. Click **Create firewall rule** and set:
   - **Name:** `allow-solarsim`
   - **Targets:** All instances in the network
   - **Source IPv4 ranges:** `0.0.0.0/0`
   - **Protocols and ports:** tick **TCP** and type `47620,47621`
3. Click **Create**.

(Shortcut: in Cloud Shell, the `>_` icon at the top right, run
`gcloud compute firewall-rules create allow-solarsim --allow=tcp:47620,tcp:47621 --source-ranges=0.0.0.0/0`)

## 3. Install the relay

1. Back in **VM instances**, click **SSH** next to `solarsim-relay`. A terminal window opens in your browser.
2. In that window, click **Upload file** (the up-arrow at the top) and choose **SolarSimRelay-Linux**.
3. Type these two lines, pressing Enter after each:

   ```
   chmod +x SolarSimRelay-Linux
   sudo ./SolarSimRelay-Linux install
   ```

It prints something like:

```
Done! The relay is running and starts by itself after every reboot.

  Address for the app (Multi-player > Relay server):  34.123.45.67
  Panel:     https://34.123.45.67:47621   (your browser warns once: Advanced > Proceed)
  Password:  abcd-efgh-jkmn-pqrs
```

**Write down the password.** You can always see it again with `sudo /opt/solarsim/SolarSimRelay password`.

## 4. Play

- Every player, once: SolarSim > **New Galaxy > Multi-player > Relay server**, then type the address (e.g. `34.123.45.67`).
- The host taps **Host a game** and gets a code like `XKW-FGE` on the bar at the top.
- Friends tap **Join a host** and type the code.

## 5. The panel

Open `https://YOUR-ADDRESS:47621` on any computer or phone.
- The browser warns that the connection "isn't private". It's safe: the relay made its own certificate.
  Click **Advanced**, then **Proceed**.
- Sign in with the password.

You'll see every game running: its code, player count, how long it has run, data used and last activity,
with a **Close** button for each. There's also a live log. Wrong passwords are slowed down and locked out after 8 tries.

---

## Good to know

- **Keep the address the same.** The server keeps its address while it runs. If you *stop* and *start* it,
  Google may give it a new one, and players would have to type the new one.
  To fix it for good: search **IP addresses**, find the server's external address and choose **Promote to static**.
  Check the price Google shows before confirming; addresses can cost money when not attached to a running server.
- **Stay free.** Keep to one e2-micro, a standard disk of 30 GB or less, and one of the three regions above.
  The free tier includes a limited amount of outgoing data each month. A co-op game uses only a few KB per second,
  so normal play fits. To be safe, set a spending alert: search **Budgets & alerts**, create a budget of $1,
  and Google emails you if anything ever costs money.
- **Update the relay:** upload the new `SolarSimRelay-Linux` the same way and run `sudo ./SolarSimRelay-Linux install` again.
  Your password stays the same.
- **See the log without the panel:** `sudo journalctl -u solarsim-relay -f`
- **Remove it:** `sudo /opt/solarsim/SolarSimRelay uninstall`
