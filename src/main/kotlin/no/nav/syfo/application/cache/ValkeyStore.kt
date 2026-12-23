package no.nav.syfo.application.cache

import com.fasterxml.jackson.databind.exc.MismatchedInputException
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import redis.clients.jedis.RedisClient
import redis.clients.jedis.exceptions.JedisConnectionException
import redis.clients.jedis.params.SetParams
import java.lang.Exception

class ValkeyStore(private val redisClient: RedisClient) : IValkeyStore {

    private val log: Logger = LoggerFactory.getLogger("no.nav.syfo.application.cache")

    override fun get(key: String): String? {
        try {
            return redisClient.get(key)
        } catch (e: JedisConnectionException) {
            log.warn("Got connection error when fetching from valkey! Continuing without cached value", e)
            return null
        } catch (e: MismatchedInputException) {
            log.error("Got deserialization error when fetching from valkey! Continuing without cached value", e)
            return null
        } catch (e: Exception) {
            log.error("Got error when fetching from valkey! Continuing without cached value", e)
            return null
        }
    }

    override fun set(key: String, value: String, expireSeconds: Long) {
        try {
            redisClient.set(
                key,
                value,
                SetParams().ex(expireSeconds),
            )
        } catch (e: JedisConnectionException) {
            log.warn("Got connection error when storing in valkey! Continue without caching", e)
        }
    }
}
