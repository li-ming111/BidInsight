package com.bidguard.infra.aspect;

import com.bidguard.auth.CurrentUser;
import com.bidguard.common.BizException;
import com.bidguard.common.annotation.Idempotent;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;

/**
 * 幂等：客户端通过 Idempotency-Key 请求头声明幂等键，未携带时不做拦截。
 */
@Aspect
@Component
public class IdempotentAspect {
    private static final String HEADER = "Idempotency-Key";

    private final StringRedisTemplate redis;

    public IdempotentAspect(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Around("@annotation(idempotent)")
    public Object around(ProceedingJoinPoint pjp, Idempotent idempotent) throws Throwable {
        String idemKey = currentHeader();
        if (idemKey == null || idemKey.isBlank()) {
            return pjp.proceed();
        }
        String key = buildKey(pjp, idempotent, idemKey);
        Boolean acquired = redis.opsForValue()
            .setIfAbsent(key, "1", Duration.ofSeconds(idempotent.ttlSeconds()));
        if (!Boolean.TRUE.equals(acquired)) {
            throw BizException.conflict("请勿重复提交");
        }
        try {
            return pjp.proceed();
        } catch (Throwable t) {
            redis.delete(key);
            throw t;
        }
    }

    private String currentHeader() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return request.getHeader(HEADER);
        }
        return null;
    }

    private String buildKey(ProceedingJoinPoint pjp, Idempotent idempotent, String idemKey) {
        String base = idempotent.key().isBlank()
            ? ((MethodSignature) pjp.getSignature()).getMethod().getName()
            : idempotent.key();
        String principal;
        try {
            principal = String.valueOf(CurrentUser.id());
        } catch (Exception e) {
            principal = "anonymous";
        }
        return "idem:" + base + ":" + principal + ":" + idemKey;
    }
}
