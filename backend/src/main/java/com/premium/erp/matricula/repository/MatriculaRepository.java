package com.premium.erp.matricula.repository;

import com.premium.erp.dominio.Matricula;
import java.util.List;

public interface MatriculaRepository {
    public record VacanteDto(Long seccionId, String nivel, String grado, String seccion, String sucursal,
                             int capacidad, int matriculados, int disponibles) {}
    public record SeccionLock(Long id, Long anioEscolarId, int capacidad, boolean activo) {}
    public record MatriculaLock(Long id, Long anioEscolarId, Long seccionId, String estado) {}

    List<Matricula> listar(long e, Long anioId, Long seccionId, Long alumnoId, String estado);
    Matricula obtener(long e, long id);
    List<VacanteDto> vacantes(long e, long anioId);
    SeccionLock bloquearSeccion(long e, long seccionId);
    MatriculaLock bloquearMatricula(long e, long id);
    String estadoAnio(long e, long anioId);
    String estadoAlumno(long e, long alumnoId);
    String matriculaPrevia(long anioId, long alumnoId);
    Integer ocupadas(long seccionId);
    long insertar(long e, long anioId, long alumnoId, long seccionId, String observaciones);
    void actualizarEstado(long id, String estado);
    void actualizarSeccion(long id, long nuevaSeccionId);
}
