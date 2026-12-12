package com.example.mpazpro.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** Solo respuestas, nunca RUT/PIN/tokens. La identidad corresponde al alumno verificado.
 * Se conserva también tras confirmar para poder recuperar el ACK perdido por la UI.
 */
@Entity(tableName="envios_supabase", primaryKeys=["catalogoId","estudianteId","actividadId","numero"],
    indices=[Index(value=["operacion"],unique=true)])
data class EnvioSupabaseEntity(
    val catalogoId: String,
    val estudianteId: String,
    val actividadId: Long,
    val numero: Int,
    val respuesta: Int,
    val operacion: String,
    val confirmado: Boolean = false,
    val resultadoJson: String? = null
)

@Dao
interface EnvioSupabaseDao {
    @Insert(onConflict=OnConflictStrategy.IGNORE)
    suspend fun insertar(envio: EnvioSupabaseEntity): Long
    @Query("SELECT * FROM envios_supabase WHERE catalogoId=:catalogo AND estudianteId=:estudiante AND actividadId=:actividad AND numero=:numero")
    suspend fun buscar(catalogo: String, estudiante: String, actividad: Long, numero: Int): EnvioSupabaseEntity?
    @Query("SELECT * FROM envios_supabase WHERE catalogoId=:catalogo AND estudianteId=:estudiante AND confirmado=0 ORDER BY actividadId, numero")
    suspend fun pendientes(catalogo: String, estudiante: String): List<EnvioSupabaseEntity>
    @Query("UPDATE envios_supabase SET confirmado=1,resultadoJson=:resultado WHERE catalogoId=:catalogo AND estudianteId=:estudiante AND operacion=:operacion AND confirmado=0")
    suspend fun confirmar(catalogo: String, estudiante: String, operacion: String, resultado: String): Int
}
