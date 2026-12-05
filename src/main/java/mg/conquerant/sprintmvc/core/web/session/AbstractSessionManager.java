package mg.conquerant.sprintmvc.core.web.session;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mg.conquerant.sprintmvc.core.config.Config;
import mg.conquerant.sprintmvc.core.mapping.MethodMapping;
import mg.conquerant.sprintmvc.core.security.User;

public abstract class AbstractSessionManager implements SessionManager {

    protected static final String REQ_SESSION = "ACTUAL";
    private final String sessionAttribute;
    private final String profile;

    public AbstractSessionManager() {
        String configuredAttr = Config.getProperty("sprintmvc.session");
        this.sessionAttribute = (configuredAttr != null && !configuredAttr.isBlank())
                ? configuredAttr.trim()
                : "sprintmvc.session";

        this.profile = Config.getProperty("session.profile");
    }

    @Override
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

    @Override
    public void checkSessionRole(HttpServletRequest request, HttpServletResponse response, MethodMapping toTest)
            throws Exception {
        Session currentSession = getSession(request);
        Object rawUser = (currentSession != null && profile != null)
                ? currentSession.getAttribute(profile)
                : null;

        if (!(rawUser instanceof User)) {
            throwExceptionRole(response);
        } else if (rawUser instanceof User user) {
            if (!toTest.isPermitted(user.getRole()))
                throwExceptionRole(response);
        }
    }

    private void throwExceptionRole(HttpServletResponse response) throws Exception {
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
    }
}