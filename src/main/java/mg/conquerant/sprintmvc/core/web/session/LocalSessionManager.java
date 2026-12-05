package mg.conquerant.sprintmvc.core.web.session;

import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

public class LocalSessionManager extends AbstractSessionManager {

    private static final String REQ_SNAPSHOT = "SNAPSHOT";

    @Override
    public Session getSession(HttpServletRequest request) throws Exception {
        Object cached = request.getAttribute(REQ_SESSION);
        if (cached instanceof Session s)
            return s;
        intializeSession(request, null);
        return (Session) request.getAttribute(REQ_SESSION);
    }

    @Override
    public void sync(HttpServletRequest request) throws Exception {
        try {
            HttpSession httpSession = request.getSession(false);
            if (httpSession == null) {
                return;
            }
            Session source = getSession(request);
            Map<String, Object> snapshot = (Map<String, Object>) request.getAttribute(REQ_SNAPSHOT);
            if (snapshot == null) {
                snapshot = Map.of();
            }
            Map<String, Object> current = source.getAttributes();

            for (String key : snapshot.keySet()) {
                if (!current.containsKey(key)) {
                    httpSession.removeAttribute(key);
                }
            }

            for (Map.Entry<String, Object> e : current.entrySet()) {
                if (!snapshot.containsKey(e.getKey()) || snapshot.get(e.getKey()) != e.getValue()) {
                    httpSession.setAttribute(e.getKey(), e.getValue());
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void intializeSession(HttpServletRequest request, HttpServletResponse response) throws Exception {
        Session local = Session.buildSessionInstance(request.getSession());
        request.setAttribute(REQ_SESSION, local);
        request.setAttribute(REQ_SNAPSHOT, new HashMap<>(local.getAttributes()));
    }

    @Override
    public void invalidate(HttpServletRequest request, HttpServletResponse response) {
        HttpSession s = request.getSession(false);
        if (s != null)
            s.invalidate();
    }
}
