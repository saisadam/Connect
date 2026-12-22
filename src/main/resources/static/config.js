// Where is the Spring Boot backend?
//
// - Backend serves this page itself (localhost, or the Render address): leave apiBase as it is.
//   The page then talks to the server it was loaded from.
// - Frontend hosted separately (for example on Vercel): put your Render address here, for example
//   apiBase: 'https://my-social-app.onrender.com'   (no slash at the end)
window.APP_CONFIG = {
  apiBase: 'https://connect-2l7h.onrender.com/',
};
