## What holds for the whole family
- {app} creates no accounts, shows no ads and includes no trackers or analytics.
- Your data and settings (tests, places, surveys, access point names, hosts and notices) stay on the phone, in the app's private storage, and are left out of backups. They are deleted when you uninstall the app or clear its data in Android's settings.
- We do not sell or share personal information.

## Internet
- The speed test only uses Cloudflare's public server (speed.cloudflare.com), with filler data. Cloudflare sees your public IP address, like any website.
- «Network latency» gives a TCP knock with no data to the hosts you type on the phone; the name is looked up with your phone's DNS.
- Nothing else goes to the internet.

## Your local network
- «Discover» asks only your own network when you tap «Search»: a knock at each address of your network, mDNS, SSDP (and the UPnP description of devices on your network), NetBIOS and the system name over read-only SNMP. The list lives in memory and is not kept.
- A device's page pings it and checks a short list of common ports only when you tap, and only on your network. No passwords, no attacks.
- «Between devices» opens no port when you enter. Only if you tap «Let another phone measure» does it open a random one and announce it on your network; it accepts a single phone of your own network and closes when the test ends, after 2 minutes without a test, after 3 minutes in any case, or when you leave the page or the app. The AI cannot open it. The results are kept on the phone.
- DNS latency is measured only when your DNS server is on your network and private DNS is off.

## Permissions
- Location and nearby Wi‑Fi devices: only so Android shows network and access point names. Redes never reads where you are.
- Phone: each SIM's carrier, technology and signal. Bluetooth: listening to nearby adverts while you search. Camera: seeing what is in front of you during a survey; no picture is kept.
- Notifications (Android 13+): only if you turn on «Connection notices» (off by default).

## Arka
- IPC connection with Gateway Hub (off by default): only if you turn it on can Arka (signed with the same key) read, inside the phone, your connection, tests, signal, latency and the last device search. Arka sees the local addresses of your router, your DNS server, the hosts you typed and the other phone of a test between devices; never the addresses of the other devices found in a search. With write access it can start a speed or latency test; it can never scan or test an address the AI picks. No ports, no relay and no internet.

## Feedback and links
- Feedback and suggestions: {app} prepares the report and you choose which app sends it. With «Shake to report» a screenshot is kept in the app's temporary storage; it only leaves if you share it.
- Links such as «Rate us» open your browser on a third-party site, with its own policy.

## Children
{app} is not aimed at children under 13 and we do not knowingly collect children's data.

## Your rights
Ecuador's Personal Data Protection Law gives you the rights of access, rectification, deletion, objection and portability. Since we do not receive your data, you can exercise them yourself on the phone. For any question: github.com/{repo} (Issues).
