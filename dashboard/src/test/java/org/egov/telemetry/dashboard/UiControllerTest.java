package org.egov.telemetry.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;

/** Errors a browser sees are the dashboard's own pages, not the framework's. */
class UiControllerTest {

    private String render(HttpStatus status) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/partner-dashboard/nope");
        req.setContextPath("/partner-dashboard");
        ModelAndView mv = new UiController().resolveErrorView(req, status, Map.of());
        assertEquals(status, mv.getStatus());
        MockHttpServletResponse res = new MockHttpServletResponse();
        mv.getView().render(Map.of(), req, res);
        return res.getContentAsString();
    }

    @Test
    void anUnknownAddressGetsThePagesUnderTheServicePath() throws Exception {
        String html = render(HttpStatus.NOT_FOUND);
        assertTrue(html.contains("<base href=\"/partner-dashboard/\" />"), "the pages show their own 'not found'");
    }

    @Test
    void anyOtherErrorGetsAPlainPageWithAWayBack() throws Exception {
        String html = render(HttpStatus.INTERNAL_SERVER_ERROR);
        assertTrue(html.contains("Something went wrong"));
        assertTrue(html.contains("href=\"/partner-dashboard/\""));
        assertTrue(!html.contains("Whitelabel") && !html.contains("Exception"));
    }
}
