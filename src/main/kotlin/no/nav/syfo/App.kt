package no.nav.syfo

import com.typesafe.config.ConfigFactory
import io.ktor.server.application.*
import io.ktor.server.config.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import no.nav.syfo.application.ApplicationState
import no.nav.syfo.application.Environment
import no.nav.syfo.application.api.apiModule
import no.nav.syfo.application.cache.ValkeyStore
import no.nav.syfo.client.azuread.AzureAdClient
import no.nav.syfo.client.graphapi.GraphApiClient
import no.nav.syfo.client.wellknown.getWellKnown
import no.nav.syfo.veiledernavn.VeilederService
import org.slf4j.LoggerFactory
import redis.clients.jedis.*

const val applicationPort = 8080

fun main() {
    val applicationState = ApplicationState()
    val environment = Environment()

    val valkeyConfig = environment.valkeyConfig
    val redisClientConfig = DefaultJedisClientConfig.builder()
        .autoNegotiateProtocol(false)
        .user(valkeyConfig.valkeyUsername)
        .password(valkeyConfig.valkeyPassword)
        .database(valkeyConfig.valkeyDB)
        .apply {
            if (valkeyConfig.ssl) {
                sslOptions(SslOptions.defaults())
            }
        }
        .build()
    val cache = ValkeyStore(
        RedisClient.builder()
            .hostAndPort(valkeyConfig.host, valkeyConfig.port)
            .clientConfig(redisClientConfig)
            .build(),
    )
    val azureAdClient = AzureAdClient(
        azureAppClientId = environment.azureAppClientId,
        azureAppClientSecret = environment.azureAppClientSecret,
        azureOpenidConfigTokenEndpoint = environment.azureOpenidConfigTokenEndpoint,
        graphApiUrl = environment.graphapiUrl,
        cache = cache,
    )
    val graphApiClient = GraphApiClient(
        azureAdClient = azureAdClient,
        baseUrl = environment.graphapiUrl,
        cache = cache,
    )

    val veilederService = VeilederService(
        graphApiClient = graphApiClient,
    )

    val applicationEngineEnvironment = applicationEnvironment {
        log = LoggerFactory.getLogger("ktor.application")
        config = HoconApplicationConfig(ConfigFactory.load())
    }
    val server = embeddedServer(
        factory = Netty,
        environment = applicationEngineEnvironment,
        configure = {
            connector {
                port = applicationPort
            }
            connectionGroupSize = 8
            workerGroupSize = 8
            callGroupSize = 16
        },
        module = {
            val wellKnownInternalAzureAD = getWellKnown(
                wellKnownUrl = environment.azureAppWellKnownUrl
            )
            apiModule(
                applicationState = applicationState,
                environment = environment,
                wellKnownInternalAzureAD = wellKnownInternalAzureAD,
                veilederService = veilederService,
            )
            monitor.subscribe(ApplicationStarted) { application ->
                applicationState.ready = true
                application.environment.log.info("Application is ready, running Java VM ${Runtime.version()}")
            }
            monitor.subscribe(ApplicationStopPreparing) {
                applicationState.ready = false
            }
        }
    )

    server.start(wait = true)
}
