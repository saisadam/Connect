# Social Networking Platform with Posts, Chat and Notifications

A basic, working version of the project: users can register, log in, manage a profile, share posts, like and
comment, follow other users, chat in real time and receive notifications.

**Technologies:** Java 17, Spring Boot 3.3, Spring Security (JWT), Spring Data MongoDB, WebSocket, Maven,
HTML5, CSS3, JavaScript. The interface has light and dark themes, loading placeholders, an image viewer and a
mobile bottom bar.

## Requirements covered

| Requirement | Where it is implemented |
|---|---|
| User registration and login | `AuthController`, BCrypt password hashing |
| Authentication | JWT tokens (`JwtService`, `JwtFilter`, `SecurityConfig`) |
| Profile management | `UserController` (`GET/PUT /api/users/me`, `GET /api/users/{id}`) |
| Posts | `PostController` (create, feed, delete) |
| Likes and comments | `PostController` (`/like`, `/comments`) |
| Follow system | `UserController` (`POST/DELETE /api/users/{id}/follow`) |
| Chat / messaging, real-time | `ChatController` + `RealtimeHandler` (WebSocket at `/ws`) |
| Notifications | `NotificationService`, `NotificationController` (follow, like, comment), pushed live |
| REST APIs + MongoDB | all controllers, `repository` package |
| HTML5 / CSS3 / JavaScript UI | `src/main/resources/static` |

## How to run

You need **JDK 17+**, **Maven 3.8+** and a **MongoDB** server.

1. Start MongoDB. Either install it locally, or with Docker:
   ```
   docker compose up -d
   ```
   (or use a MongoDB Atlas URI, see below)
2. From this folder run:
   ```
   mvn spring-boot:run
   ```
3. Open <http://localhost:8080>, create two accounts (use a second browser or a private window for the second one)
   and try following, posting, commenting, chatting and watching the notifications arrive live.

### Deploying for the best experience (Vercel frontend + Render backend)

The page (`src/main/resources/static`) can be hosted on **Vercel**, so it opens instantly, while the Spring Boot
API runs on **Render**. If Render's free server is asleep, the app shows its own *"Waking up the server..."*
message and retries by itself instead of failing. Running everything on Render alone also still works.

**1. Backend on Render**
1. Push this project to GitHub. On Render choose **New -> Web Service**, select the repo, runtime **Docker**
   (the `Dockerfile` is included). Pick a region close to your users (for example Singapore) and the same
   region for your MongoDB Atlas cluster.
2. Environment tab: `MONGODB_URI`, `JWT_SECRET`, `IMAGEKIT_PRIVATE_KEY`, `BREVO_API_KEY`, `MAIL_FROM_EMAIL`,
   `GOOGLE_CLIENT_ID` (optional) and `ALLOWED_ORIGINS` = your Vercel address, for example
   `https://my-social-app.vercel.app` (several addresses can be separated by commas).
3. In MongoDB Atlas -> Network Access allow Render (for a demo: `0.0.0.0/0`). In Brevo -> Security keep IP blocking off.

**2. Frontend on Vercel**
1. Open `src/main/resources/static/config.js` and set `apiBase` to your Render address, for example
   `https://my-social-app.onrender.com`, then push to GitHub.
2. On Vercel choose **Add New -> Project**, import the repo, and set **Root Directory** to
   `src/main/resources/static` (if the repo contains the `social-platform` folder, use
   `social-platform/src/main/resources/static`). Framework preset **Other**, leave the build command empty. Deploy.
3. Put the Vercel address into Render's `ALLOWED_ORIGINS` (step 1.2) and into Google Cloud -> Credentials ->
   *Authorised JavaScript origins*.

**3. Keep the free server awake (optional).** A free monitor such as UptimeRobot that opens
`https://my-social-app.onrender.com/api/auth/config` every 5 minutes stops the server from sleeping.

### Image posting (ImageKit)

Users can attach a photo from their phone or computer when they write a post. The image is uploaded to
[ImageKit](https://imagekit.io) and only its URL is stored in MongoDB.

1. Create a free ImageKit account, open **Developer options** and copy the **Private key**.
2. Set it as an environment variable before starting the app (on Render: *Environment* tab):
   ```
   IMAGEKIT_PRIVATE_KEY=private_xxxxxxxxxxxx
   ```
3. Never commit the private key to Git. The browser resizes big photos before uploading.

### Online status and profile images

- **Active status:** chat shows a green dot and "Online" while the other person has the app open, and
  "Last seen ..." after they leave. It updates live over the WebSocket (`presence` events).
- **Profile photo and banner:** on your own profile use **Change photo** and **Change banner** to upload from
  your phone or computer (uses the same ImageKit key). Photos are cropped to fit in the browser first.

### Sign up with an email code, and "Continue with Google"

**Email code (OTP).** A new user enters username, email and password, then a 6-digit code is emailed to them.
The account is created only after the code is entered (code valid 10 minutes, 5 tries, resend after 60 s).
Emails are sent with the Brevo HTTPS API, because free hosts such as Render block SMTP.

1. Create a free account at <https://www.brevo.com>, then **Senders & IP** -> add and verify your sender email.
2. **SMTP & API** -> **API keys** -> create a key.
3. Set `BREVO_API_KEY` (the key) and `MAIL_FROM_EMAIL` (the verified sender address).

If these are not set, the code is printed in the server console instead, which is handy for local testing.

**Continue with Google.** The button appears on the login page when `GOOGLE_CLIENT_ID` is set.

1. <https://console.cloud.google.com> -> **APIs & Services** -> **OAuth consent screen** (External) -> fill the basics.
2. **Credentials** -> **Create credentials** -> **OAuth client ID** -> type **Web application**.
3. Under **Authorised JavaScript origins** add `http://localhost:8080` and your Render URL (for example
   `https://your-app.onrender.com`). No redirect URI is needed.
4. Copy the **Client ID** and set it as `GOOGLE_CLIENT_ID`.

Google users get a username made from their email and can use the app straight away.

### Configuration (`src/main/resources/application.properties`)

| Setting | Environment variable | Default |
|---|---|---|
| MongoDB connection | `MONGODB_URI` | `mongodb://localhost:27017/socialdb` |
| JWT signing secret (32+ characters) | `JWT_SECRET` | a development placeholder: **change it** |
| ImageKit private key (needed to post images) | `IMAGEKIT_PRIVATE_KEY` | empty (posting images is disabled until set) |
| Brevo API key (sends the email codes) | `BREVO_API_KEY` | empty (code is printed in the console) |
| Verified sender email for the codes | `MAIL_FROM_EMAIL` | empty |
| Google OAuth client id | `GOOGLE_CLIENT_ID` | empty (Google button hidden) |
| Frontend address(es) allowed to call the API | `ALLOWED_ORIGINS` | empty (localhost is always allowed) |

## Project structure

```
src/main/java/com/social
  SocialApplication.java
  config/        SecurityConfig, WebSocketConfig
  security/      JwtService, JwtFilter
  model/         User, Post, Comment, Message, Notification   (MongoDB documents)
  repository/    Spring Data MongoDB repositories
  service/       NotificationService, ViewService, RealtimeHandler (WebSocket)
  web/           Auth, User, Post, Chat, Notification controllers, error handler
  dto/           request / response records with validation
src/main/resources
  application.properties
  static/        index.html, css/style.css, js/app.js   (single-page frontend)
```

## REST API (all except `/api/auth/*` need `Authorization: Bearer <token>`)

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/auth/signup/request` | check details, email a 6-digit code |
| POST | `/api/auth/signup/verify` | enter the code, create the account, returns token |
| POST | `/api/auth/signup/resend` | send a new code |
| POST | `/api/auth/google` | Continue with Google (Google ID token), returns token |
| POST | `/api/auth/login` | log in, returns token |
| GET / PUT | `/api/users/me` | view / update own profile |
| GET | `/api/users/{id}` | view a profile |
| GET | `/api/users/search?q=` | search users |
| GET | `/api/users/{id}/posts` | posts of a user |
| POST / DELETE | `/api/users/{id}/follow` | follow / unfollow |
| POST | `/api/posts` | create a text post |
| POST / DELETE | `/api/users/me/avatar` | upload (`multipart`, field `image`) / remove profile photo |
| POST / DELETE | `/api/users/me/banner` | upload / remove profile banner |
| POST | `/api/posts/with-image` | create a post with a photo (`multipart/form-data`: `content`, `image`) |
| GET | `/api/posts/feed` | posts from people you follow, plus your own |
| GET | `/api/posts/explore` | posts from everyone |
| GET | `/api/users/{id}/followers` and `/following` | follower lists |
| POST | `/api/chat/{userId}/read` | mark messages as seen |
| DELETE | `/api/posts/{id}` | delete own post |
| POST | `/api/posts/{id}/like` | like / unlike (toggle) |
| GET / POST | `/api/posts/{id}/comments` | list / add comments |
| GET | `/api/chat/conversations` | your conversations |
| GET / POST | `/api/chat/{userId}` | message history / send a message |
| GET | `/api/notifications` | list notifications |
| GET | `/api/notifications/unread-count` | unread badge number |
| POST | `/api/notifications/read` | mark all as read |
| WebSocket | `/ws?token=<jwt>` | live `message`, `notification`, `presence`, `typing` and `seen` events |

## Ideas for the next version

Pagination and infinite scroll,
password reset by email, unit and integration tests, refresh tokens, and rate limiting.
