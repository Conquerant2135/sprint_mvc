package mg.conquerant.sprintmvc.core.web.session;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpSession;

import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@JsonIgnoreProperties(ignoreUnknown = true)
public class Session {

    private String sessionId;
    private long creationTime;
    private long lastAccessedTime;
    private Map<String, Object> attributes = new ConcurrentHashMap<>();

    public Session() {
    }

    public static Session buildSessionInstance(HttpSession session) {
        Map<String, Object> attributes = new HashMap<>();
        Enumeration<String> attributesNames = session.getAttributeNames();
        while (attributesNames.hasMoreElements()) {
            String attributeName = attributesNames.nextElement();
            Object toPut = session.getAttribute(attributeName);
            attributes.put(attributeName, toPut);
        }
        return new Session(
                session.getId(),
                session.getCreationTime(),
                session.getLastAccessedTime(),
                attributes
        );
    }

    @JsonCreator
    public Session(
            @JsonProperty("sessionId") String sessionId,
            @JsonProperty("creationTime") long creationTime,
            @JsonProperty("lastAccessedTime") long lastAccessedTime,
            @JsonProperty("attributes") Map<String, Object> initialAttributes) {
        this.sessionId = sessionId;
        this.creationTime = creationTime;
        this.lastAccessedTime = lastAccessedTime;
        if (initialAttributes != null) {
            this.attributes.putAll(initialAttributes);
        }
    }

    public Object getAttribute(String name) {
        return attributes.get(name);
    }

    public void setAttribute(String name, Object value) {
        attributes.put(name, value);
    }

    public void removeAttribute(String name) {
        attributes.remove(name);
    }

    public Map<String, Object> getAttributes() {
        return attributes;
    }

    public void setAttributes(Map<String, Object> attributes) {
        this.attributes = new ConcurrentHashMap<>();
        if (attributes != null) {
            this.attributes.putAll(attributes);
        }
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public long getCreationTime() {
        return creationTime;
    }

    public void setCreationTime(long creationTime) {
        this.creationTime = creationTime;
    }

    public long getLastAccessedTime() {
        return lastAccessedTime;
    }

    public void setLastAccessedTime(long lastAccessedTime) {
        this.lastAccessedTime = lastAccessedTime;
    }
}