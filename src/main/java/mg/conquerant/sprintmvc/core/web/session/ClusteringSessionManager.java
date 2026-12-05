package mg.conquerant.sprintmvc.core.web.session;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mg.conquerant.sprintmvc.core.config.Config;

public class ClusteringSessionManager extends AbstractSessionManager {

    private static final String COOKIE_SID = "SID";
    private static final String REQ_SID = "CURRENT_SID";
    private static final String REQ_INVALIDATED = "CURRENT_SESSION_INVALIDATED";
    private static final String PAYLOAD_KEY = "payload";
    private static final int COOKIE_MAX_AGE = 1800;

    private final RedisSessionManager redisSessionManager;
    private final ObjectMapper objectMapper;

    public ClusteringSessionManager() {
        super();
        this.objectMapper = createObjectMapper();
        this.redisSessionManager = new RedisSessionManager();
    }

    private ObjectMapper createObjectMapper() {
        BasicPolymorphicTypeValidator.Builder builder = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("mg.conquerant.")
                .allowIfSubType("java.");

        // ex: session.allowed.packages=mg.conquest.,com.monapp.
        String extra = Config.getProperty("session.allowed.packages");
        if (extra != null) {
            for (String p : extra.split(",")) {
                if (!p.isBlank()) {
                    builder.allowIfSubType(p.trim());
                }
            }
        }

        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.activateDefaultTyping(builder.build(), ObjectMapper.DefaultTyping.NON_FINAL);
        return mapper;
    }

    private String extractCookieValue(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private void addSidCookie(HttpServletResponse response, String sid, int maxAge) {
        Cookie c = new Cookie(COOKIE_SID, sid);
        c.setHttpOnly(true);
        c.setPath("/");
        c.setMaxAge(maxAge);
        response.addCookie(c);
    }

    @Override
    public void intializeSession(HttpServletRequest request, HttpServletResponse response) throws Exception {
        try {
            String sid = extractCookieValue(request, COOKIE_SID);
            Session sessionObj = null;

            // 1. Session existante ?
            if (sid != null && !sid.isBlank()) {
                Map<String, String> data = redisSessionManager.getSession(sid);
                if (data != null && data.get(PAYLOAD_KEY) != null) {
                    sessionObj = objectMapper.readValue(data.get(PAYLOAD_KEY), Session.class);
                } else {
                    sid = null; // cookie périmé
                }
            } else {
                sid = null;
            }

            // 2. Sinon, on en crée une
            if (sid == null) {
                long now = System.currentTimeMillis();
                sessionObj = new Session(UUID.randomUUID().toString(), now, now, Map.of());
                sid = redisSessionManager.createSession(
                        Map.of(PAYLOAD_KEY, objectMapper.writeValueAsString(sessionObj)));
                sessionObj.setSessionId(sid);
                redisSessionManager.setAttribute(sid, PAYLOAD_KEY, objectMapper.writeValueAsString(sessionObj));
            }

            // 3. Cookie posé ou renouvelé dans les deux cas
            addSidCookie(response, sid, COOKIE_MAX_AGE);

            request.setAttribute(REQ_SID, sid);
            request.setAttribute(REQ_SESSION, sessionObj);
        } catch (Exception e) {
            throw new RuntimeException("Failed to initialize Redis session", e);
        }
    }

    @Override
    public Session getSession(HttpServletRequest request) throws Exception {
        // Même objet pendant toute la requête
        Object cached = request.getAttribute(REQ_SESSION);
        if (cached instanceof Session s) {
            return s;
        }

        // Secours : intializeSession n'a pas tourné, on lit sans créer
        try {
            String sid = extractCookieValue(request, COOKIE_SID);
            if (sid != null && !sid.isBlank()) {
                Map<String, String> data = redisSessionManager.getSession(sid);
                if (data != null && data.get(PAYLOAD_KEY) != null) {
                    Session loaded = objectMapper.readValue(data.get(PAYLOAD_KEY), Session.class);
                    request.setAttribute(REQ_SID, sid);
                    request.setAttribute(REQ_SESSION, loaded);
                    return loaded;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to load session from Redis", e);
        }
        return null;
    }

    @Override
    public void sync(HttpServletRequest request) throws Exception {
        if (request.getAttribute(REQ_INVALIDATED) != null) {
            return; // ne pas réécrire une session supprimée
        }
        Session source = getSession(request);
        if (source == null) {
            return;
        }
        String sid = (String) request.getAttribute(REQ_SID);
        if (sid == null || sid.isBlank()) {
            sid = extractCookieValue(request, COOKIE_SID);
        }
        if (sid != null && !sid.isBlank()) {
            redisSessionManager.setAttribute(sid, PAYLOAD_KEY, objectMapper.writeValueAsString(source));
        }
    }

    @Override
    public void invalidate(HttpServletRequest request, HttpServletResponse response) throws Exception {
        request.setAttribute(REQ_INVALIDATED, true);
        String sid = (String) request.getAttribute(REQ_SID);
        if (sid == null || sid.isBlank()) {
            sid = extractCookieValue(request, COOKIE_SID);
        }
        if (sid != null && !sid.isBlank()) {
            redisSessionManager.invalidate(sid); // à créer dans RedisSessionManager : un DEL
            addSidCookie(response, "", 0);
        }
    }
}