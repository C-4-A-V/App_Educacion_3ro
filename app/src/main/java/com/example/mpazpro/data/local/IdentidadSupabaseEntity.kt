package com.example.mpazpro.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query

/** UUID real de Auth y catálogo; el correo nunca es la clave de asociación. */
@Entity(tableName="identidades_supabase",primaryKeys=["catalogoId","usuarioUuid"],
    foreignKeys=[ForeignKey(entity=DocenteEntity::class,parentColumns=["id"],childColumns=["docenteLocalId"],onDelete=ForeignKey.RESTRICT)],
    indices=[Index(value=["catalogoId","docenteLocalId"],unique=true),Index(value=["catalogoId","docenteServidorId"],unique=true),Index(value=["docenteLocalId"])])
data class IdentidadSupabaseEntity(val catalogoId: String, val usuarioUuid: String, val docenteServidorId: Long, val docenteLocalId: Long)

@Dao
interface IdentidadSupabaseDao {
    @Query("SELECT * FROM identidades_supabase WHERE catalogoId=:catalogo AND usuarioUuid=:usuario")
    suspend fun buscar(catalogo: String, usuario: String): IdentidadSupabaseEntity?
    @Query("SELECT * FROM identidades_supabase WHERE catalogoId=:catalogo AND docenteLocalId=:local")
    suspend fun buscarPorLocal(catalogo: String, local: Long): IdentidadSupabaseEntity?
    @Insert suspend fun insertar(identidad: IdentidadSupabaseEntity)
}
