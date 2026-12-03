# SkyNav live server (free, about 10 minutes, one time)

This small server passes positions between SkyNav phones:
- you see all SkyNav pilots flying within 60 km on your map;
- your retrieve driver or friends follow you on a web page (your "live link").

It runs on Cloudflare Workers. The free plan is plenty for a club or comp: about 100,000 requests a day,
and one pilot sends one request every 10 seconds.

## Deploy

1. Create a free account at https://dash.cloudflare.com/sign-up
2. Install Node.js (LTS) from https://nodejs.org on your computer.
3. Open a terminal in this `server` folder and run:
   ```
   npm install -g wrangler
   wrangler login          # opens the browser – allow access
   wrangler deploy
   ```
4. Wrangler prints the address, e.g. `https://skynav-live.<your-name>.workers.dev`.
   Opening it in a browser should show "SkyNav live server is running."
5. In the app: Settings → Live tracking & nearby pilots → paste that address.
   Every pilot who should see the others uses the same address (share it with your club).

## Updating the server (keep it in step with the apps)

The code in this GitHub repository (`skynavsupport-hash/SkyNav`, folder `server`) is the one to deploy: older copies
(the first zip) are out of date. Either way keeps the server's secrets (MAPTILER_KEY, GH_IPA_TOKEN, ADMIN_KEY…), which
live in Cloudflare.

- **From GitHub, one click:** Actions → "Deploy server" → Run workflow. Needs two repository secrets once
  (Settings → Secrets and variables → Actions): `CLOUDFLARE_API_TOKEN` (Cloudflare → My Profile → API Tokens → Create
  Token → "Edit Cloudflare Workers") and `CLOUDFLARE_ACCOUNT_ID` (Cloudflare → Workers & Pages → Account ID).
- **From your computer:** get the latest code (`git pull`, or GitHub → Code → Download ZIP), open a terminal in its
  `server` folder and run `npx wrangler deploy` (after `npx wrangler login` the first time).

## Sharp satellite map on the live pages (optional)

Without a key the live pages' Satellite button uses Sentinel-2 imagery (free, about 10 m per pixel).
For sharp imagery, give the server a MapTiler key:
```
npx wrangler secret put MAPTILER_KEY
```
In your MapTiler account restrict the key to your server's address (Allowed HTTP origins), because
the key is visible in the page. If MapTiler refuses (monthly limit used up), the page switches back to Sentinel-2.

## iPhone test version (optional)

The page `/iphone` lets testers download SkyNav for iPhone (SkyNav.ipa from the private GitHub repository's release
"iphone-latest") – only pilots signed in on My flights, or anyone with an invite code. Two secrets:
```
npx wrangler secret put GH_IPA_TOKEN    # GitHub token that can only read the SkyNav repository (see below)
npx wrangler secret put ADMIN_KEY       # any long password you choose: opens /iphone/admin
```
GH_IPA_TOKEN: GitHub → Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate:
repository access "Only select repositories" → SkyNav; permissions → Contents: **Read-only**; nothing else.
Then `/iphone/admin` (type the ADMIN_KEY) makes invite codes, each with a tester's name and how many downloads it allows,
and shows the latest downloads. Send a tester the code's link (Copy link). Withdraw a code at any time.

## Privacy

- A pilot is only shown while their app has "Share my position while flying" switched on **and** they are flying.
- Positions older than 3 minutes are hidden. Tracks are kept only in the server's memory, for at most 12 hours.
- Other pilots only see a short id, so they can't open your live link. Only people you send the link to can follow you.
