package mg.conquerant.sprintmvc.core.web.session;

import java.util.Map;
import java.util.UUID;

import mg.conquerant.sprintmvc.core.config.Config;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

public class RedisSessionManager {

    private static final String COOKIE_ID = "SID";
    private static final int TTL_SECONDS = 1800;

    private final JedisPool pool;

    public RedisSessionManager() {
        JedisPoolConfig config = new JedisPoolConfig();
        String host = Config.getProperty("redis.host");
        String portProp = Config.getProperty("redis.port");
        int port = 6379;

        if (host == null || host.isBlank()) {
            host = "127.0.0.1";
        } else {
            host = host.trim();
        }

        if (portProp != null && !portProp.isBlank()) {
            port = Integer.parseInt(portProp.trim());
        }
        this.pool = new JedisPool(config, host, port);
    }

    public String createSession(Map<String, String> initialData) {
        String sessionId = UUID.randomUUID().toString();
        String key = keyFor(sessionId);

        try (Jedis jedis = pool.getResource()) {
            if (initialData != null && !initialData.isEmpty()) {
                jedis.hset(key, initialData);
            } else {
                jedis.hset(key, "created", "1");
            }
            jedis.expire(key, TTL_SECONDS);
        }
        
        return sessionId;
    }

    public Map<String, String> getSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        String key = keyFor(sessionId);

        try (Jedis jedis = pool.getResource()) {
            if (!jedis.exists(key)) {
                return null;
            }
            jedis.expire(key, TTL_SECONDS);
            return jedis.hgetAll(key);
        }
    }

    public void setAttribute(String sessionId, String attr, String value) {
        String key = keyFor(sessionId);
        try (Jedis jedis = pool.getResource()) {
            jedis.hset(key, attr, value);
            jedis.expire(key, TTL_SECONDS);
        }
    }

    public void invalidate(String sessionId) {
        if (sessionId != null && !sessionId.isBlank()) {
            try (Jedis jedis = pool.getResource()) {
                jedis.del(keyFor(sessionId));
            }
        }
    }

    public void close() {
        pool.close();
    }

    private String keyFor(String sessionId) {
        return "session:" + sessionId;
    }
}
