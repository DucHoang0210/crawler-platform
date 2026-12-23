package com.dev.service;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.data.redis.core.StringRedisTemplate;

import org.springframework.data.redis.core.script.DefaultRedisScript;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;


@Service
@RequiredArgsConstructor
public class PriceMonitorLockService {

    private final StringRedisTemplate
            redisTemplate;


    @Value(
            "${crawler.redis.key-prefix:crawler:local}"
    )
    private String keyPrefix;


    private static final DefaultRedisScript<Long>
            UNLOCK_SCRIPT =
            new DefaultRedisScript<>(
                    """
                    if redis.call('get', KEYS[1]) == ARGV[1]
                    then
                        return redis.call('del', KEYS[1])
                    else
                        return 0
                    end
                    """,
                    Long.class
            );


    // =========================================================
    // TRY LOCK
    // =========================================================

    public String tryLock(
            String schemaName,
            Long listingId
    ) {

        return tryLock(schemaName, String.valueOf(listingId), Duration.ofMinutes(2));
    }

    /** @param target tên thứ cần khóa, duy nhất trong tenant */
    public String tryLock(
            String schemaName,
            String target,
            Duration ttl
    ) {

        String key =
                buildKey(
                        schemaName,
                        target
                );


        String lockToken =
                UUID.randomUUID()
                        .toString();


        Boolean acquired =
                redisTemplate
                        .opsForValue()
                        .setIfAbsent(
                                key,
                                lockToken,
                                ttl
                        );


        if (
                !Boolean.TRUE.equals(
                        acquired
                )
        ) {

            return null;
        }


        return lockToken;
    }


    // =========================================================
    // UNLOCK
    // =========================================================

    public void unlock(
            String schemaName,
            Long listingId,
            String lockToken
    ) {

        unlock(schemaName, String.valueOf(listingId), lockToken);
    }

    public void unlock(
            String schemaName,
            String target,
            String lockToken
    ) {

        redisTemplate.execute(
                UNLOCK_SCRIPT,
                Collections.singletonList(
                        buildKey(
                                schemaName,
                                target
                        )
                ),
                lockToken
        );
    }


    private String buildKey(
            String schemaName,
            String target
    ) {

        return keyPrefix
                + ":lock:price-monitor:"
                + schemaName
                + ":"
                + target;
    }
}