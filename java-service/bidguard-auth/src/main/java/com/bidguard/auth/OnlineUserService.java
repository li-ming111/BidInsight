package com.bidguard.auth;

import com.bidguard.auth.dto.OnlineUserResp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class OnlineUserService {
    private static final String ZSET_KEY = "online:users";
    private static final String BLACKLIST_PREFIX = "blacklist:user:";

    private final StringRedisTemplate redis;
    private final long expireSeconds;

    public OnlineUserService(StringRedisTemplate redis,
                             @Value("${bidguard.jwt.expire-seconds}") long expireSeconds) {
        this.redis = redis;
        this.expireSeconds = expireSeconds;
    }

    public void markOnline(Long userId, String username) {
        String member = userId + ":" + username;
        redis.opsForZSet().add(ZSET_KEY, member, System.currentTimeMillis());
        redis.expire(ZSET_KEY, Duration.ofSeconds(expireSeconds + 60));
    }

    public List<OnlineUserResp> listOnline() {
        long min = System.currentTimeMillis() - expireSeconds * 1000L;
        Set<String> members = redis.opsForZSet().rangeByScore(ZSET_KEY, min, Double.MAX_VALUE);
        List<OnlineUserResp> result = new ArrayList<>();
        if (members == null) {
            return result;
        }
        for (String member : members) {
            Double score = redis.opsForZSet().score(ZSET_KEY, member);
            int idx = member.indexOf(':');
            Long userId = idx > 0 ? Long.valueOf(member.substring(0, idx)) : null;
            String username = idx > 0 ? member.substring(idx + 1) : member;
            result.add(new OnlineUserResp(userId, username, score == null ? null : score.longValue()));
        }
        return result;
    }

    public void kick(Long userId) {
        redis.opsForValue().set(BLACKLIST_PREFIX + userId, String.valueOf(System.currentTimeMillis()),
            Duration.ofSeconds(expireSeconds));
        Set<String> members = redis.opsForZSet().range(ZSET_KEY, 0, -1);
        if (members != null) {
            String prefix = userId + ":";
            for (String member : members) {
                if (member.startsWith(prefix)) {
                    redis.opsForZSet().remove(ZSET_KEY, member);
                }
            }
        }
    }

    public boolean isBlacklisted(Long userId, Long issuedAtMillis) {
        try {
            String value = redis.opsForValue().get(BLACKLIST_PREFIX + userId);
            if (value == null) {
                return false;
            }
            return issuedAtMillis == null || issuedAtMillis <= Long.parseLong(value);
        } catch (Exception e) {
            return false;
        }
    }
}
