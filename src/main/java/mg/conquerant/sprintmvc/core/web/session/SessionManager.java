package mg.conquerant.sprintmvc.core.web.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import mg.conquerant.sprintmvc.core.config.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

public class SessionManager {

    private static final String COOKIE_SID = "SID";
    private static final String REQ_SESSION = "CURRENT_SESSION";
    private static final String REQ_SID = "CURRENT_SID";
    private static final String PAYLOAD_KEY = "payload";

    private final boolean redisMode;
    private final String sessionAttribute;
    private final String profile;
    private final RedisSessionManager redisSessionManager;
    private final ObjectMapper objectMapper;

    public SessionManager() {
        String prop = Config.getProperty("redis.mode");
        this.redisMode = prop != null && Boolean.parseBoolean(prop.trim());

        String configuredAttr = Config.getProperty("sprintmvc.session");
        this.sessionAttribute = (configuredAttr != null && !configuredAttr.isBlank())
                ? configuredAttr.trim()
                : "SPRINTMVC_SESSION";

        this.profile = Config.getProperty("session.profile");
        this.objectMapper = createObjectMapper();
        this.redisSessionManager = this.redisMode ? new RedisSessionManager() : null;
    }

    private ObjectMapper createObjectMapper() {
        BasicPolymorphicTypeValidator ptv = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("mg.conquerant.")
                .allowIfSubType("java.")
                .build();

        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.activateDefaultTyping(ptv, ObjectMapper.DefaultTyping.NON_FINAL);
        return mapper;
    }

    public void intializeSession(HttpServletRequest request, HttpServletResponse response) {
        if (!redisMode || redisSessionManager == null) {
            HttpSession httpSession = request.getSession();
            Session local = (Session) httpSession.getAttribute(sessionAttribute);
            if (local == null) {
                local = Session.buildSessionInstance(httpSession);
                httpSession.setAttribute(sessionAttribute, local);
            }
            request.setAttribute(REQ_SESSION, local);
            return;
        }

        try {
            String sid = extractCookieValue(request, COOKIE_SID);
            Session sessionObj = null;

            if (sid != null && !sid.isBlank()) {
                Map<String, String> data = redisSessionManager.getSession(sid);
                if (data != null && data.get(PAYLOAD_KEY) != null) {
                    sessionObj = objectMapper.readValue(data.get(PAYLOAD_KEY), Session.class);
                } else {
                    sid = null;
                }
            }

            if (sid == null) {
                sessionObj = new Session(
                        java.util.UUID.randomUUID().toString(),
                        System.currentTimeMillis(),
                        System.currentTimeMillis(),
                        Map.of()
                );
                String json = objectMapper.writeValueAsString(sessionObj);
                sid = redisSessionManager.createSession(Map.of(PAYLOAD_KEY, json));

                Cookie cookie = new Cookie(COOKIE_SID, sid);
                cookie.setHttpOnly(true);
                cookie.setPath("/");
                cookie.setMaxAge(1800);
                response.addCookie(cookie);
            }

            request.setAttribute(REQ_SID, sid);
            request.setAttribute(REQ_SESSION, sessionObj);
        } catch (Exception e) {
            throw new RuntimeException("Failed to initialize Redis session", e);
        }
    }

    public Session getSession(HttpServletRequest request) {
        Object cached = request.getAttribute(REQ_SESSION);
        if (cached instanceof Session s) {
            return s;
        }

        if (!redisMode) {
            HttpSession httpSession = request.getSession();
            Session source = (Session) httpSession.getAttribute(sessionAttribute);
            if (source == null) {
                source = Session.buildSessionInstance(httpSession);
                httpSession.setAttribute(sessionAttribute, source);
            }
            request.setAttribute(REQ_SESSION, source);
            return source;
        }

        try {
            String sid = extractCookieValue(request, COOKIE_SID);
            if (sid != null && !sid.isBlank() && redisSessionManager != null) {
                Map<String, String> data = redisSessionManager.getSession(sid);
                if (data != null && !data.isEmpty()) {
                    Map<String, Object> attributes = new HashMap<>();

                    for (Map.Entry<String, String> entry : data.entrySet()) {
                        String key = entry.getKey();
                        String rawValue = entry.getValue();

                        if (rawValue == null) {
                            attributes.put(key, null);
                            continue;
                        }

                        try {
                            attributes.put(key, objectMapper.readValue(rawValue, Object.class));
                        } catch (Exception ignored) {
                            attributes.put(key, rawValue);
                        }
                    }

                    Session loaded = new Session(
                            sid,
                            System.currentTimeMillis(),
                            System.currentTimeMillis(),
                            attributes
                    );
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

    public void persistSession(HttpServletRequest request) {
        if (!redisMode || redisSessionManager == null) {
            return;
        }
        try {
            String sid = (String) request.getAttribute(REQ_SID);
            if (sid == null || sid.isBlank()) {
                sid = extractCookieValue(request, COOKIE_SID);
            }
            Session current = getSession(request);
            if (sid != null && !sid.isBlank() && current != null) {
                String json = objectMapper.writeValueAsString(current);
                redisSessionManager.setAttribute(sid, PAYLOAD_KEY, json);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to persist session to Redis", e);
        }
    }

    public void checkSessionExistence(HttpServletRequest request, HttpServletResponse response) throws Exception {
        Session rawSession = getSession(request);

        if (rawSession == null || rawSession.getAttribute(sessionAttribute) == null) {
            response.setContentType("application/json");
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setCharacterEncoding("UTF-8");
            response.getOutputStream().print(
                    """
                        {
                            "message" : "You must be logged in to access this resource",
                            "error" : "Error 401"
                        }
                    """);
            throw new RuntimeException("User must be logged to access the resource");
        }
    }

    public void checkSessionRole(HttpServletRequest request, HttpServletResponse response) throws Exception {
        Session currentSession = getSession(request);
        Object rawUser = (currentSession != null && profile != null)
                ? currentSession.getAttribute(profile)
                : null;

        if (!(rawUser instanceof mg.conquerant.sprintmvc.core.security.User user)) {
            response.setContentType("application/json");
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setCharacterEncoding("UTF-8");
            response.getOutputStream().print(
                    """
                        {
                            "message" : "Role not authorized",
                            "error" : "Error 403"
                        }
                    """);
            throw new RuntimeException("Role not authorized");
        }
    }

    public void sync(HttpServletRequest request) {
    try {
        Session source = getSession(request);
        if (source == null) {
            return;
        }

        if (!redisMode) {
            HttpSession httpSession = request.getSession();
            List<String> attributeNames = new ArrayList<>(Collections.list(httpSession.getAttributeNames()));
            for (String attribute : attributeNames) {
                if (!source.getAttributes().containsKey(attribute) && !attribute.equals(sessionAttribute)) {
                    httpSession.removeAttribute(attribute);
                }
            }
            source.getAttributes().forEach(httpSession::setAttribute);
            httpSession.setAttribute(sessionAttribute, source);
            return;
        }

        if (redisSessionManager != null) {
            String sid = (String) request.getAttribute(REQ_SID);
            if (sid == null || sid.isBlank()) {
                sid = extractCookieValue(request, COOKIE_SID);
            }
            if (sid != null && !sid.isBlank()) {
                String json = objectMapper.writeValueAsString(source);
                redisSessionManager.setAttribute(sid, PAYLOAD_KEY, json);
                request.setAttribute(REQ_SESSION, source);
            }
        }
        } catch (Exception e) {
            throw new RuntimeException("Failed to sync session", e);
        }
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
}