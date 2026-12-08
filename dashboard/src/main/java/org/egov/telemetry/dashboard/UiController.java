package org.egov.telemetry.dashboard;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.boot.webmvc.autoconfigure.error.ErrorViewResolver;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.View;

/**
 * The dashboard pages (built from dashboard-ui into static/). Every page address answers with the same index.html,
 * with its {@code <base href>} set to where the service is hosted, so the pages, their assets and the API calls work
 * at "/" or under a path such as "/partner-dashboard/". Signing in is the security filter's job: an unsigned visitor
 * reaches Keycloak before this runs.
 *
 * <p>Errors a browser sees are the dashboard's own too: an unknown address gets the pages (which show "page not
 * found" with the menu), any other error a short plain page. API callers still get the JSON error.
 */
@Controller
public class UiController implements ErrorViewResolver {

    @GetMapping({"/", "/accounts", "/accounts/**", "/instances/**", "/going-live", "/usage", "/citizens", "/services",
            "/data-health"})
    public ResponseEntity<String> page(HttpServletRequest request) throws IOException {
        String html = index(request.getContextPath());
        if (html == null) {
            return ResponseEntity.status(503).contentType(MediaType.TEXT_PLAIN)
                    .body("The dashboard pages are not in this build.");
        }
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).cacheControl(CacheControl.noStore()).body(html);
    }

    @Override
    public ModelAndView resolveErrorView(HttpServletRequest request, HttpStatus status, Map<String, Object> model) {
        String html;
        try {
            html = status == HttpStatus.NOT_FOUND ? index(request.getContextPath()) : null;
        } catch (IOException e) {
            html = null;
        }
        String body = html != null ? html : "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<title>Partner onboarding</title></head><body style=\"font-family:Roboto,sans-serif;color:#363636;"
                + "background:#EEEEEE;padding:32px\"><h1 style=\"font-size:24px\">Something went wrong</h1>"
                + "<p>The dashboard couldn't answer this request. Try again in a moment.</p>"
                + "<p><a href=\"" + request.getContextPath() + "/\" style=\"color:#0B4B66\">Back to the overview</a></p>"
                + "</body></html>";
        ModelAndView mv = new ModelAndView(new Html(body));
        mv.setStatus(status);
        return mv;
    }

    /** index.html with its base set to the service's path, or null when the pages are not in this build. */
    private static String index(String contextPath) throws IOException {
        ClassPathResource index = new ClassPathResource("static/index.html");
        if (!index.exists()) {
            return null;
        }
        try (InputStream in = index.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("<base href=\"/\" />", "<base href=\"" + contextPath + "/\" />");
        }
    }

    private record Html(String body) implements View {
        @Override
        public String getContentType() {
            return MediaType.TEXT_HTML_VALUE;
        }

        @Override
        public void render(Map<String, ?> model, HttpServletRequest request, HttpServletResponse response)
                throws IOException {
            response.setContentType("text/html;charset=UTF-8");
            response.setHeader("Cache-Control", "no-store");
            response.getWriter().write(body);
        }
    }
}
