package eu.kanade.tachiyomi.network.interceptor

import android.content.Context
import android.webkit.WebSettings
import androidx.core.content.ContextCompat
import com.shinku.reader.util.system.WebViewUtil
import eu.kanade.tachiyomi.network.AndroidCookieJar
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkAll
import io.mockk.verify
import okhttp3.Cookie
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class CloudflareInterceptorTest {

    private lateinit var context: Context
    private lateinit var cookieJar: AndroidCookieJar
    private var guardEnabled = true

    @BeforeEach
    fun setUp() {
        guardEnabled = true
        context = mockk(relaxed = true)
        cookieJar = mockk(relaxed = true)
        mockkStatic(ContextCompat::class)
        every { ContextCompat.getMainExecutor(any()) } returns Executor { it.run() }
        mockkObject(WebViewUtil)
        every { WebViewUtil.supportsWebView(any()) } returns true
        mockkStatic(WebSettings::class)
        every { WebSettings.getDefaultUserAgent(any()) } returns "TestAgent/1.0"
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    private fun newInterceptor(): CloudflareInterceptor {
        return CloudflareInterceptor(
            context = context,
            cookieManager = cookieJar,
            isCloudflareGuardEnabled = { guardEnabled },
            defaultUserAgentProvider = { "TestAgent/1.0" },
        )
    }

    private fun buildResponse(
        url: String = "https://example.com/manga",
        code: Int = 200,
        server: String? = "cloudflare",
        cfMitigated: String? = null,
    ): Response {
        val request = Request.Builder().url(url).build()
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(code)
            .message(if (code == 200) "OK" else "Forbidden")
            .body("".toResponseBody("text/plain".toMediaType()))
            .apply {
                if (server != null) header("Server", server)
                if (cfMitigated != null) header("cf-mitigated", cfMitigated)
            }
            .build()
    }

    @Test
    fun `shouldIntercept matches cf-mitigated challenge on cloudflare servers when enabled`() {
        val interceptor = newInterceptor()

        interceptor.shouldIntercept(
            buildResponse(code = 403, server = "cloudflare", cfMitigated = "challenge"),
        ) shouldBe true
        interceptor.shouldIntercept(
            buildResponse(code = 503, server = "cloudflare-nginx", cfMitigated = "challenge"),
        ) shouldBe true
    }

    @Test
    fun `shouldIntercept ignores non-challenge responses or disabled guard`() {
        val interceptor = newInterceptor()

        // Missing cf-mitigated header
        interceptor.shouldIntercept(
            buildResponse(code = 403, server = "cloudflare", cfMitigated = null),
        ) shouldBe false
        // Non-Cloudflare server
        interceptor.shouldIntercept(
            buildResponse(code = 403, server = "nginx", cfMitigated = "challenge"),
        ) shouldBe false

        // Guard toggled off
        guardEnabled = false
        interceptor.shouldIntercept(
            buildResponse(code = 403, server = "cloudflare", cfMitigated = "challenge"),
        ) shouldBe false
    }

    @Test
    fun `intercept passes non-challenged responses through without reading cookies`() {
        val interceptor = newInterceptor()
        val request = Request.Builder().url("https://example.com/ok").build()
        val okResponse = buildResponse(url = "https://example.com/ok", code = 200)
        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(request) } returns okResponse

        val result = interceptor.intercept(chain)

        result.code shouldBe 200
        verify(exactly = 0) { cookieJar.get(any()) }
    }

    @Test
    fun `concurrent requests to same host solve Cloudflare challenge only once`() {
        val clearanceValue = AtomicReference<String?>(null)
        every { cookieJar.get(any()) } answers {
            val value = clearanceValue.get()
            if (value != null) {
                listOf(
                    Cookie.Builder()
                        .name("cf_clearance")
                        .value(value)
                        .domain("example.com")
                        .build(),
                )
            } else {
                emptyList()
            }
        }
        every { cookieJar.remove(any(), any(), any()) } answers {
            clearanceValue.set(null)
            1
        }

        val reqA = Request.Builder().url("https://example.com/a").build()
        val reqB = Request.Builder().url("https://example.com/b").build()

        val solveCount = AtomicInteger(0)
        val interceptor = spyk(newInterceptor(), recordPrivateCalls = true)
        for (req in listOf(reqA, reqB)) {
            every {
                interceptor["resolveWithWebView"](eq(req), isNull<String>())
            } answers {
                solveCount.incrementAndGet()
                clearanceValue.set("solved-clearance-token")
            }
        }

        // Ensure both threads complete their read-locked challenge response before either takes the write lock
        val bothChallenged = CyclicBarrier(2)

        fun createChain(request: Request): Interceptor.Chain {
            val calls = AtomicInteger(0)
            return mockk<Interceptor.Chain>(relaxed = true) {
                every { request() } returns request
                every { proceed(any()) } answers {
                    val req = firstArg<Request>()
                    if (calls.getAndIncrement() == 0) {
                        bothChallenged.await(5, TimeUnit.SECONDS)
                        buildResponse(
                            url = req.url.toString(),
                            code = 403,
                            server = "cloudflare",
                            cfMitigated = "challenge",
                        )
                    } else {
                        buildResponse(
                            url = req.url.toString(),
                            code = 200,
                            server = "cloudflare",
                            cfMitigated = null,
                        )
                    }
                }
            }
        }

        val pool = Executors.newFixedThreadPool(2)
        try {
            val f1 = pool.submit(Callable { interceptor.intercept(createChain(reqA)).code })
            val f2 = pool.submit(Callable { interceptor.intercept(createChain(reqB)).code })
            f1.get(10, TimeUnit.SECONDS) shouldBe 200
            f2.get(10, TimeUnit.SECONDS) shouldBe 200
        } finally {
            pool.shutdownNow()
        }

        solveCount.get() shouldBe 1
    }
}
