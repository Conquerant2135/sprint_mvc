package mg.conquerant.sprintmvc.core.web.session;

import java.lang.reflect.Method;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mg.conquerant.sprintmvc.core.mapping.MethodMapping;

public interface SessionManager {
    public Session getSession(HttpServletRequest request) throws Exception;
    public void sync(HttpServletRequest request) throws Exception;
    public void checkSessionExistence(HttpServletRequest request, HttpServletResponse response) throws Exception;
    public void checkSessionRole(HttpServletRequest request, HttpServletResponse response,MethodMapping toTest) throws Exception;
    public void intializeSession(HttpServletRequest request,HttpServletResponse response) throws Exception;
    public void invalidate(HttpServletRequest request, HttpServletResponse response) throws Exception;
}
