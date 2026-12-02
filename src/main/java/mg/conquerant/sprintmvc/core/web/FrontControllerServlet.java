package mg.conquerant.sprintmvc.core.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import mg.conquerant.sprintmvc.core.config.Config;
import mg.conquerant.sprintmvc.core.context.ApplicationContainer;
import mg.conquerant.sprintmvc.core.mapping.MethodMapping;
import mg.conquerant.sprintmvc.core.mapping.UrlInfo;
import mg.conquerant.sprintmvc.core.security.User;
import mg.conquerant.sprintmvc.core.web.view.ModelAndView;
import mg.conquerant.sprintmvc.core.web.view.ViewResolver;
import mg.conquerant.sprintmvc.utils.JsonConverter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@MultipartConfig
public class FrontControllerServlet extends HttpServlet {

    private static final String REDIS_COOKIE_NAME = "SID";
    private static final String REQ_REDIS_SESSION = "_redisSessionObj";
    private static final String REQ_REDIS_SID = "_redisSessionId";

    private transient Map<UrlInfo, MethodMapping> routesMapping;
    private transient ViewResolver viewResolver;
    private transient ApplicationContainer beanContainer;
    private transient JsonConverter converter;
    private transient String sessionVerification;
    private transient String profileKey;
    private final transient String sessionAttribute = Config.getProperty("sprintmvc.session");
    private transient boolean redisMode;
    private transient RedisSessionManager redisSessionManager;
    private final transient ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        processRequest(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        processRequest(request, response);
    }

    @SuppressWarnings("unchecked")
    @Override
    public void init() throws ServletException {
        routesMapping = (Map<UrlInfo, MethodMapping>) getServletContext().getAttribute("routesMapping");
        viewResolver = (ViewResolver) getServletContext().getAttribute("viewResolver");
        beanContainer = (ApplicationContainer) getServletContext().getAttribute("beanContainer");
        converter = (JsonConverter) getServletContext().getAttribute("converter");
        sessionVerification = (String) getServletContext().getAttribute("sessionVerification");
        profileKey = (String) getServletContext().getAttribute("profileKey");

        String prop = Config.getProperty("redis.mode");
        redisMode = prop != null && Boolean.parseBoolean(prop.trim());

        if (redisMode) {
            this.redisSessionManager = new RedisSessionManager();
        }
    }

    @Override
    public void destroy() {
        if (redisSessionManager != null) {
            redisSessionManager.close();
        }
    }

    private void loadFromRedisIfEnabled(HttpServletRequest request, HttpServletResponse response) {
        if (!redisMode || redisSessionManager == null) {
            return;
        }
        try {
            String sid = extractCookie(request, REDIS_COOKIE_NAME);
            Session loaded = null;

            if (sid != null && !sid.isBlank()) {
                Map<String, String> hash = redisSessionManager.getSession(sid);
                if (hash != null && hash.containsKey("payload")) {
                    loaded = objectMapper.readValue(hash.get("payload"), Session.class);
                } else {
                    sid = null;
                }
            }

            if (sid == null) {
                loaded = new Session();
                String json = objectMapper.writeValueAsString(loaded);
                sid = redisSessionManager.createSession(Map.of("payload", json));
                Cookie cookie = new Cookie(REDIS_COOKIE_NAME, sid);
                cookie.setHttpOnly(true);
                cookie.setPath(request.getContextPath().isEmpty() ? "/" : request.getContextPath());
                cookie.setMaxAge(1800);
                response.addCookie(cookie);
            }

            request.setAttribute(REQ_REDIS_SID, sid);
            request.setAttribute(REQ_REDIS_SESSION, loaded);

            HttpSession httpSession = request.getSession();
            httpSession.setAttribute(sessionAttribute, loaded);
            sync(httpSession);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void saveToRedisIfEnabled(HttpServletRequest request) {
        if (!redisMode || redisSessionManager == null) {
            return;
        }
        try {
            String sid = (String) request.getAttribute(REQ_REDIS_SID);
            Session current = (Session) request.getSession().getAttribute(sessionAttribute);
            if (sid != null && current != null) {
                String json = objectMapper.writeValueAsString(current);
                redisSessionManager.setAttribute(sid, "payload", json);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String extractCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) {
            if (name.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }

    private void sync(HttpSession session) {
        try {
            Session source = (Session) session.getAttribute(sessionAttribute);

            System.out.println("READING THE SESSION VARIABLE");
            if (source == null) {
                return;
            }

            List<String> attributeNames = Collections.list(session.getAttributeNames());

            System.out.println("SYNC STATE");

            for (String attribute : attributeNames) {
                if (!source.getAttributes().containsKey(attribute) && !attribute.equals(sessionAttribute)) {
                    session.removeAttribute(attribute);
                }
            }

            source.getAttributes().forEach((key, value) -> {
                System.out.println(key);
                session.setAttribute(key, value);
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    protected void checkSessionExistence(HttpServletRequest request, HttpServletResponse response, MethodMapping toTest) throws Exception {
        HttpSession session = request.getSession();
        Session source = (Session) session.getAttribute(sessionAttribute);
        Session rawSession = (Session) session.getAttribute(sessionAttribute);
        System.out.println("--- DEBUG SESSION ---");
        System.out.println("Objet brut en session : " + rawSession);
        if (rawSession != null) {
            System.out.println("Classe de l'objet : " + rawSession.getClass().getName());
            System.out.println("ClassLoader de l'objet : " + rawSession.getClass().getClassLoader());
            System.out.println("ClassLoader du Servlet : " + this.getClass().getClassLoader());
        }
        if (session.getAttribute(sessionAttribute) == null
                || source == null) {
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

    protected void checkSessionRole(HttpServletRequest request, HttpServletResponse response, MethodMapping toTest) throws Exception {
        User toView = (User) request.getSession().getAttribute(profileKey);
        if (toView == null || !toTest.isPermitted(toView.getRole())) {
            response.setContentType("application/json");
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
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

    protected void processRequest(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String contextPath = request.getContextPath();
        String targetResource = request.getRequestURI().substring(contextPath.length());

        UrlInfo urlInfo = new UrlInfo(targetResource, null);
        urlInfo.setMethod(request.getMethod());

        try {
            loadFromRedisIfEnabled(request, response);

            if (routesMapping.containsKey(urlInfo)) {

                MethodMapping toTest = routesMapping.get(urlInfo);

                if (toTest.isAuthNeeded()) {
                    checkSessionExistence(request, response, toTest);
                }

                if (toTest.isRestricted()) {
                    checkSessionRole(request, response, toTest);
                }

                Object res = toTest.execute(beanContainer, request, response);
                sync(request.getSession());
                saveToRedisIfEnabled(request);

                if (res instanceof ModelAndView mv) {
                    viewResolver.render(mv, request, response);
                } else if (toTest.isJson()) {
                    if (res instanceof String ressource) {
                        response.getOutputStream().print(ressource);
                    } else {
                        response.setContentType("application/json");
                        response.getOutputStream().print(
                                converter.toJson(res));
                    }
                } else if (res instanceof String ressource) {
                    viewResolver.render(new ModelAndView(ressource), request, response);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}