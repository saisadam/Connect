# v8: parent consent instead of the 18+ limit

- No age limit. Users under 18 give a parent's email and need the code sent to the parent
- The parent email and consent time are saved on the user
- Google sign-in now only logs in existing accounts, so it cannot skip the consent step
- Terms and Privacy Policy updated

# v7: policy pages and account deletion

- Pages: /privacy-policy, /terms, /community-guidelines, /contact, /delete-account
- Account deletion confirmed by email code (`/api/account/delete-code`, `/api/account/delete`)
- Contact form saved in the `grievances` collection and emailed to `SUPPORT_EMAIL`
  (default connect.socialnetworkplatform@gmail.com)
- Sign-up now needs age 18+ and acceptance of the terms
- `static/vercel.json` gives Vercel the short page addresses

# What changed in v6, and where

Java paths are under `src/main/java/com/social`, web paths under `src/main/resources/static`.

| Feature | Files |
|---|---|
| Home shows followed users' posts, with an Explore tab | `web/PostController.java` (feed, explore), `js/app.js` (loadFeed) |
| Followers and following lists | `web/UserController.java`, `repository/UserRepository.java`, `js/app.js` (loadFollows) |
| Change or delete profile photo and banner (Profile > Edit profile) | `js/app.js` (loadProfile, photoRow) |
| Message seen ticks | `model/Message.java` (readAt), `web/ChatController.java` (read), `js/app.js` (paintSeen) |
| Typing indicator | `service/RealtimeHandler.java` (handleTextMessage), `js/app.js` (onTypingInput) |
| Phone Back button moves inside the app | `js/app.js` (navigation section) |
| Keyboard stays open in chat, full-screen chat on phones | `js/app.js` (setupChatInput), `css/style.css` (phones) |
| Fonts (Outfit and Manrope, stored in `fonts/`) | `css/style.css` (top) |
| New logo, favicon and design | `img/`, `favicon.ico`, `css/style.css`, `index.html` |

## Use your own logo
Replace these files and keep the same names (square images):

- `img/logo.svg` (logo inside the app). For a PNG logo, add it to `img/` and change `/img/logo.svg` in `index.html`.
- `img/favicon.svg`, `favicon.ico`, `img/favicon-32.png` (browser tab)
- `img/icon-192.png`, `img/icon-512.png`, `img/apple-touch-icon.png` (phone home screen)

`img/logo-full.png` is the logo with name and tagline, for your report or PPT.
Browsers cache favicons, so refresh with Ctrl+F5 or use a private window.
