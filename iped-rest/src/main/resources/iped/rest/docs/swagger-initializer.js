// Replaces the swagger-initializer.js of the Swagger UI webjar, which loads the
// Petstore demo, so that the UI at /docs shows the IPED REST API.
window.onload = function() {
  window.ui = SwaggerUIBundle({
    // relative to /docs/, so it also works behind a reverse proxy with a path prefix
    url: new URL("../swagger.json", window.location.href).href,
    dom_id: "#swagger-ui",
    deepLinking: true,
    presets: [
      SwaggerUIBundle.presets.apis,
      SwaggerUIStandalonePreset
    ],
    plugins: [
      SwaggerUIBundle.plugins.DownloadUrl
    ],
    layout: "StandaloneLayout",
    validatorUrl: null
  });
};
