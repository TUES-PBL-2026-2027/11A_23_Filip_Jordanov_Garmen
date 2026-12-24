package bg.tues.garmin;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Sends the session cookie and keeps the new one, like a real browser. */
class Browser {

    private final MockMvc web;
    private Cookie session;

    Browser(MockMvc web) {
        this.web = web;
    }

    ResultActions send(String path, String json) throws Exception {
        return perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions read(String path) throws Exception {
        return perform(get(path));
    }

    ResultActions change(String path, String json) throws Exception {
        return perform(put(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions upload(String path, byte[] file) throws Exception {
        return perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_OCTET_STREAM).content(file));
    }

    ResultActions remove(String path) throws Exception {
        return perform(delete(path).with(csrf()));
    }

    String sessionId() {
        return session.getValue();
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        if (session != null) {
            request.cookie(session);
        }
        ResultActions result = web.perform(request);
        Cookie changed = result.andReturn().getResponse().getCookie("SESSION");
        session = changed != null ? changed : session;
        return result;
    }
}
