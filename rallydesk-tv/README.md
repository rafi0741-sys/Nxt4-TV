# RallyDesk TV (v1.0)

Native Android TV app that shows the RallyDesk TV board full screen.

- Always full screen; the screen never sleeps
- Retries every 10 seconds by itself when the board can't be reached
- Starts with the TV (Android 10+ needs "Display over other apps" allowed once)
- BACK or MENU on the remote opens the menu: Reload / Local server / Online / Other address / Start with TV / Exit
- Plain http allowed, so the local server works: `http://192.168.68.50/?tv=1&event=live`
- Online: `https://rdc-pickleball.rafi0741.workers.dev/?tv=1&event=live`

Built by `.github/workflows/build-rallydesk-tv.yml` on every push to the `rallydesk-tv` branch.
Download the APK from the run's Artifacts (RallyDesk-TV-apk).
