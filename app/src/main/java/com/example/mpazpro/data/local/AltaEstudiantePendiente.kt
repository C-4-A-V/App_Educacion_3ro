package com.example.mpazpro.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** La clave identifica un alta; no contiene PIN, RUT ni tokens. */
@Entity(
    tableName = "altas_estudiante_supabase",
    foreignKeys = [ForeignKey(entity = EstudianteEntity::class, parentColumns = ["id"],
        childColumns = ["estudianteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["operacion"], unique = true)],
    primaryKeys = ["estudianteId"]
)
data class AltaEstudiantePendiente(
    val estudianteId: Long,
    val operacion: String,
    val catalogoId: String? = null,
    val usuarioUuid: String? = null,
    val cursoServidorId: Long? = null,
    val estudianteServidorId: String? = null
)

@Dao
interface AltaEstudiantePendienteDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertar(alta: AltaEstudiantePendiente): Long

    @Query("SELECT * FROM altas_estudiante_supabase WHERE estudianteId = :id")
    suspend fun buscar(id: Long): AltaEstudiantePendiente?

    @Query("SELECT a.* FROM altas_estudiante_supabase a JOIN estudiantes e ON e.id = a.estudianteId WHERE e.cursoId = :curso")
    fun observarCurso(curso: Long): Flow<List<AltaEstudiantePendiente>>

    @Query("""UPDATE altas_estudiante_supabase SET catalogoId = :catalogo, usuarioUuid = :usuario, cursoServidorId = :curso
        WHERE estudianteId = :id AND catalogoId IS NULL AND usuarioUuid IS NULL AND cursoServidorId IS NULL""")
    suspend fun vincular(id: Long, catalogo: String, usuario: String, curso: Long): Int

    @Query("""UPDATE altas_estudiante_supabase SET estudianteServidorId = :remoto
        WHERE estudianteId = :id AND operacion = :operacion AND catalogoId = :catalogo
        AND usuarioUuid = :usuario AND cursoServidorId = :curso AND estudianteServidorId IS NULL""")
    suspend fun confirmar(id: Long, operacion: String, catalogo: String, usuario: String, curso: Long, remoto: String): Int
}
