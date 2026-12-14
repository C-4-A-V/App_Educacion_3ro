package com.example.mpazpro.data.remote

import com.example.mpazpro.BuildConfig
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Cliente compartido para las API del aula; la dirección depende de la variante. */
internal object RetrofitServidor {
    val instancia: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BuildConfig.URL_SERVIDOR)
            .client(okhttp3.OkHttpClient.Builder().addInterceptor { cadena ->
                impedirSpringDuranteTransicion()
                cadena.proceed(cadena.request())
            }.build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }
}

/** Fallar explícitamente en una ruta aún no migrada; nunca mezclar catálogos silenciosamente. */
internal fun impedirSpringDuranteTransicion() {
    if (SupabaseDirecto.configurado) throw java.io.IOException("Esta operación todavía requiere integración directa con Supabase")
}
