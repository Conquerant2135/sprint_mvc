package mg.conquerant.sprintmvc.core.web;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mg.conquerant.sprintmvc.core.config.Config;
import mg.conquerant.sprintmvc.core.context.ApplicationContainer;
import mg.conquerant.sprintmvc.core.mapping.MethodMapping;
import mg.conquerant.sprintmvc.core.mapping.UrlInfo;
import mg.conquerant.sprintmvc.core.web.session.LocalSessionManager;
import mg.conquerant.sprintmvc.core.web.session.SessionManager;
import mg.conquerant.sprintmvc.core.web.view.ModelAndView;
import mg.conquerant.sprintmvc.core.web.view.ViewResolver;
import mg.conquerant.sprintmvc.utils.JsonConverter;

@MultipartConfig
public class FrontControllerServlet extends HttpServlet {

    private transient Map<UrlInfo, MethodMapping> routesMapping;
    private transient ViewResolver viewResolver;
    private transient ApplicationContainer beanContainer;
    private transient JsonConverter converter;
    private transient String sessionVerification;
    private transient String profileKey;
    private transient boolean redisMode;
    private transient SessionManager sessionManager;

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
        sessionManager = new LocalSessionManager();
    }

    protected void processRequest(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String contextPath = request.getContextPath();
        String targetResource = request.getRequestURI().substring(contextPath.length());

        UrlInfo urlInfo = new UrlInfo(targetResource, null);
        urlInfo.setMethod(request.getMethod());

        try {
            sessionManager.intializeSession(request, response);

            if (routesMapping != null && routesMapping.containsKey(urlInfo)) {
                MethodMapping toTest = routesMapping.get(urlInfo);

                if (toTest.isAuthNeeded()) {
                    sessionManager.checkSessionExistence(request, response);
                }

                if (toTest.isRestricted()) {
                    sessionManager.checkSessionRole(request, response, toTest);
                }

                Object res = toTest.execute(beanContainer, request, response, sessionManager);

                if (res instanceof ModelAndView mv) {
                    viewResolver.render(mv, request, response);
                } else if (toTest.isJson()) {
                    if (res instanceof String ressource) {
                        response.getOutputStream().print(ressource);
                    } else {
                        response.setContentType("application/json");
                        response.getOutputStream().print(converter.toJson(res));
                    }
                } else if (res instanceof String ressource) {
                    viewResolver.render(new ModelAndView(ressource), request, response);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            if (!response.isCommitted() && response.getStatus() == HttpServletResponse.SC_OK) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        } finally {
            try {
                sessionManager.sync(request);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
}
