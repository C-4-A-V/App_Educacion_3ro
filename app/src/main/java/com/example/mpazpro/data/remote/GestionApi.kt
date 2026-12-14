package com.example.mpazpro.data.remote

import com.example.mpazpro.BuildConfig
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT

interface GestionApi {
    @POST("auth/v1/token?grant_type=password")
    suspend fun iniciar(@Body datos: JsonObject): Response<JsonObject>

    @POST("auth/v1/signup")
    suspend fun registrar(@Body datos: JsonObject): Response<JsonObject>

    @POST("auth/v1/recover")
    suspend fun recuperar(@Body datos: JsonObject): Response<JsonObject>

    @POST("auth/v1/verify")
    suspend fun verificar(@Body datos: JsonObject): Response<JsonObject>

    @PUT("auth/v1/user")
    suspend fun actualizar(@Header("Authorization") sesion: String, @Body datos: JsonObject): Response<JsonObject>

    @POST("rest/v1/rpc/mpaz_es_admin")
    suspend fun administrador(@Header("Authorization") sesion: String, @Body datos: JsonObject): Response<Boolean>

    @POST("rest/v1/rpc/mpaz_invitaciones")
    suspend fun invitaciones(@Header("Authorization") sesion: String, @Body datos: JsonObject): Response<JsonObject>

    @POST("rest/v1/rpc/mpaz_familia")
    suspend fun familia(@Header("Authorization") sesion: String, @Body datos: JsonObject): Response<JsonElement>

    companion object {
        fun crear(): GestionApi? {
            val clave = BuildConfig.MPAZ_SUPABASE_PUBLISHABLE_KEY
            if (clave.isBlank()) return null
            val cliente = OkHttpClient.Builder().addInterceptor { cadena ->
                cadena.proceed(cadena.request().newBuilder().header("apikey", clave).build())
            }.build()
            return Retrofit.Builder()
                .baseUrl(BuildConfig.MPAZ_SUPABASE_URL)
                .client(cliente)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(GestionApi::class.java)
        }
    }
}
