package com.app.hihlo.network_call

import okhttp3.Interceptor
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitBuilder {
    private const val BASE_URL = "https://hihlo.com/api/v1/"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .addInterceptor(provideHeaderInterceptor())  // Attach header interceptor
        .addInterceptor(provideLoggingInterceptor()) // Attach logging interceptor
        .addInterceptor(TokenInterceptor())          // Attach token interceptor (new)
        .build()

    private val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val apiService: ApiService by lazy {
        retrofit.create(ApiService::class.java)
    }

    /**
     * Same API, for post / reel / story media uploads. A big video can take
     * the server well over two minutes to process after the last byte is
     * sent, and the normal 120 s read timeout used to fail those uploads even
     * though they were fine. Slow mobile connections also need longer to open.
     */
    val uploadApiService: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(
                client.newBuilder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.MINUTES)
                    .writeTimeout(2, TimeUnit.MINUTES)
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }

    private fun provideHeaderInterceptor(): Interceptor {
        return Interceptor { chain ->
            val request = chain.request().newBuilder()
            request.addHeader("Accept", "application/json")
            request.addHeader("Content-Type", "application/json")
            chain.proceed(request.build())
        }
    }

    private fun provideLoggingInterceptor(): Interceptor {
        val bodyLogger = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
        // BODY logging copies the whole request body into memory before it is
        // sent. For a multipart media upload that means reading the entire
        // video twice (and holding it in RAM), which made post/reel uploads
        // slow and could run out of memory. Log only headers for those.
        val headersLogger = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.HEADERS
        }
        return Interceptor { chain ->
            if (chain.request().body is MultipartBody) {
                headersLogger.intercept(chain)
            } else {
                bodyLogger.intercept(chain)
            }
        }
    }
  /* // Create a trust manager that does not validate certificate chains
   val trustAllCertificates = object : X509TrustManager {
       override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
           // Trust all client certificates
       }

       override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
           // Trust all server certificates
       }

       override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
   }

    // Install the all-trusting trust manager
    val sslContext = SSLContext.getInstance("SSL")
    // Create an ssl socket factory with our all-trusting manager

    private fun getRetrofit(): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(httpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build() //Doesn't require the adapter
    }

    private val httpClient: OkHttpClient =
        OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .addInterceptor(Interceptor(fun(chain: Interceptor.Chain): Response {
                val ongoing: Request.Builder = chain.request().newBuilder()
                ongoing.addHeader("Accept", "application/json")
                ongoing.addHeader("Content-Type", "application/json")
                return chain.proceed(ongoing.build())
            })).addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BODY
            })
            .sslSocketFactory(getSSLContext(), trustAllCertificates)
            .hostnameVerifier { _, _ -> true }
            .build()

    fun getSSLContext():SSLSocketFactory{
        sslContext.init(null, arrayOf<TrustManager>(trustAllCertificates), SecureRandom())
        return sslContext.socketFactory
    }

    val apiService: ApiService = getRetrofit().create(ApiService::class.java)*/
}