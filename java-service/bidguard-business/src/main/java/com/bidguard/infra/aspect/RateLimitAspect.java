package com.bidguard.infra.aspect;

import com.bidguard.auth.CurrentUser;
import com.bidguard.common.BizException;
import com.bidguard.common.annotation.RateLimit;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

@Aspect
@Component
public class RateLimitAspect {
    private final StringRedisTemplate redis;
    private final boolean enabled;

    public RateLimitAspect(StringRedisTemplate redis,
                           @Value("${bidguard.infra.rate-limit-enabled:true}") boolean enabled) {
        this.redis = redis;
        this.enabled = enabled;
    }

    @Around("@annotation(rateLimit)")
    public Object around(ProceedingJoinPoint pjp, RateLimit rateLimit) throws Throwable {
        if (!enabled) {
            return pjp.proceed();
        }
        String key = buildKey(pjp, rateLimit);
        long now = System.currentTimeMillis();
        long windowStart = now - rateLimit.windowSeconds() * 1000L;

        redis.opsForZSet().removeRangeByScore(key, 0, windowStart);
        Long count = redis.opsForZSet().zCard(key);
        if (count != null && count >= rateLimit.limit()) {
            throw BizException.tooManyRequests("请求过于频繁，请稍后再试");
        }
        redis.opsForZSet().add(key, now + "-" + UUID.randomUUID(), now);
        redis.expire(key, Duration.ofSeconds(rateLimit.windowSeconds() + 1L));
        return pjp.proceed();
    }

    private String buildKey(ProceedingJoinPoint pjp, RateLimit rateLimit) {
        String base = rateLimit.key().isBlank()
            ? ((MethodSignature) pjp.getSignature()).getMethod().getName()
            : rateLimit.key();
        String principal;
        try {
            principal = String.valueOf(CurrentUser.id());
        } catch (Exception e) {
            principal = "anonymous";
        }
        return "rate:" + base + ":" + principal;
    }
}
