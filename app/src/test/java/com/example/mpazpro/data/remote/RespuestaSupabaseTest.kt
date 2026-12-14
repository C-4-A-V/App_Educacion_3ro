package com.example.mpazpro.data.remote

import org.junit.Assert.assertThrows
import org.junit.Test

class RespuestaSupabaseTest {
    @Test fun respuestaIntermediaNoAdmiteSolucionFiltrada() {
        assertThrows(IllegalStateException::class.java) {
            validarRespuestaSupabase(ResultadoRespuestaAula(1,1,false,false,0,"La raíz"))
        }
    }
    @Test fun aciertoDebeSerFinalYConsistente() {
        assertThrows(IllegalStateException::class.java) {
            validarRespuestaSupabase(ResultadoRespuestaAula(1,1,true,true,0,"Explicación"))
        }
        assertThrows(IllegalStateException::class.java) {
            validarRespuestaSupabase(ResultadoRespuestaAula(1,0,true,false,null,null))
        }
    }
    @Test fun admiteReintentoSinSolucionYFinalConExplicacion() {
        validarRespuestaSupabase(ResultadoRespuestaAula(1,1,false,false,null,null))
        validarRespuestaSupabase(ResultadoRespuestaAula(2,0,true,true,0,"La raíz absorbe agua"))
    }
}
