package com.premium.erp.facturacion;

import com.premium.erp.dominio.Comprobante;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.premium.erp.core.auditoria.AuditService;
import com.premium.erp.core.security.Tenant;
import com.premium.erp.saas.SaasService;
import com.premium.erp.shared.ApiException;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Facturacion electronica directa con SUNAT (SEE - Del Contribuyente): emision de boleta, factura y nota de credito
 * a partir de un cobro. Reglas clave: el cobro nunca depende de SUNAT; ACEPTADO solo con CDR; resultado incierto en
 * produccion se CONSULTA, jamas se reenvia a ciegas.
 */
@Service
public class FacturacionService {
    private static final Logger log = LoggerFactory.getLogger(FacturacionService.class);
    static final int[] ESPERA_MIN = {1, 5, 15, 60, 360, 720};
    static final int MAX_INTENTOS = 6;
    private static final Set<String> AFECTACIONES = Set.of("EXONERADO", "GRAVADO");

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final CifradoService cifrado;
    private final SunatGateway sunat;
    private final ObjectMapper mapper;
    private final TransactionTemplate tx;
    private final boolean simulado;
    private final String algoritmoFirma;
    private final ExecutorService asincrono = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "fe-envio");
        t.setDaemon(true);
        return t;
    });

    public FacturacionService(JdbcClient jdbc, AuditService audit, CifradoService cifrado, SunatGateway sunat, ObjectMapper mapper,
                              PlatformTransactionManager tm,
                              @Value("${erp.facturacion.simulado:false}") boolean simulado,
                              @Value("${erp.facturacion.algoritmo-firma:sha256}") String algoritmoFirma) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.cifrado = cifrado;
        this.sunat = sunat;
        this.mapper = mapper;
        this.tx = new TransactionTemplate(tm);
        this.simulado = simulado;
        this.algoritmoFirma = algoritmoFirma;
        if (simulado) log.warn("FACTURACION SIMULADA activa: no se contacta a SUNAT (solo para pruebas)");
    }

    // ------------------------------------------------------------------ DTOs

    public record Config(Long empresaId, boolean activo, String ambiente, boolean emitirAutomatico, String ubigeo, String departamento,
                         String provincia, String distrito, String direccionFiscal, String codigoEstablecimiento, String afectacion,
                         BigDecimal tasaIgv, String serieFactura, String serieBoleta, String serieNcFactura, String serieNcBoleta,
                         BigDecimal boletaIdentificarDesde, String estado, LocalDateTime ultimaValidacion, Boolean ultimaValidacionOk,
                         String ultimaValidacionDetalle) {}

    public record ConfigReq(Boolean activo, String ambiente, Boolean emitirAutomatico, String ubigeo, String departamento, String provincia,
                            String distrito, String direccionFiscal, String codigoEstablecimiento, String afectacion, BigDecimal tasaIgv,
                            String serieFactura, String serieBoleta, String serieNcFactura, String serieNcBoleta,
                            BigDecimal boletaIdentificarDesde) {}

    public record ClienteReq(String tipoDoc, String nroDoc, String nombre, String direccion) {}

    public record Evento(LocalDateTime fecha, String tipo, String codigo, String mensaje) {}

    record Fila(Long id, Long empresaId, Long pagoId, String tipoCodigo, String serie, Long numero, LocalDate fechaEmision,
                LocalTime horaEmision, String clienteTipoDoc, String clienteNroDoc, String clienteNombre, String clienteDireccion,
                BigDecimal opGravada, BigDecimal opExonerada, BigDecimal opInafecta, BigDecimal igv, BigDecimal total, String itemsJson,
                String ambiente, String estado, Long afectadoId, String motivoNota, String motivoTexto, String xml, Integer intentos) {}

    private static final String COLS = "id, empresa_id, pago_id, tipo_codigo, serie, numero, fecha_emision, hora_emision, cliente_tipo_doc, "
            + "cliente_nro_doc, cliente_nombre, cliente_direccion, op_gravada, op_exonerada, op_inafecta, igv, total, items_json, ambiente, "
            + "estado, afectado_id, motivo_nota, motivo_texto, xml, intentos";

    // ------------------------------------------------------------------ Configuracion

    public Config config(long e) {
        jdbc.sql("INSERT IGNORE INTO fe_config (empresa_id) VALUES (:e)").param("e", e).update();
        return jdbc.sql("SELECT * FROM fe_config WHERE empresa_id = :e").param("e", e).query(Config.class).single();
    }

    public Map<String, Object> configCompleta(long e) {
        Config c = config(e);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("config", c);
        Map<String, Object> cred = jdbc.sql("SELECT usuario_sol, (clave_sol_cifrada IS NOT NULL) AS tiene_clave, (certificado_cifrado IS NOT NULL) AS tiene_cert, "
                        + "cert_asunto, cert_serie, cert_vence FROM fe_credencial WHERE empresa_id = :e").param("e", e).query().listOfRows()
                .stream().findFirst().orElse(Map.of());
        Map<String, Object> cr = new LinkedHashMap<>();
        cr.put("usuarioSol", cred.get("usuario_sol"));
        cr.put("tieneClaveSol", cred.get("tiene_clave") != null && ((Number) cred.get("tiene_clave")).intValue() == 1);
        cr.put("tieneCertificado", cred.get("tiene_cert") != null && ((Number) cred.get("tiene_cert")).intValue() == 1);
        cr.put("certAsunto", cred.get("cert_asunto"));
        cr.put("certSerie", cred.get("cert_serie"));
        cr.put("certVence", cred.get("cert_vence") == null ? null : cred.get("cert_vence").toString());
        r.put("credenciales", cr);
        r.put("simulado", simulado);
        Map<String, Object> emp = jdbc.sql("SELECT ruc, razon_social, nombre_comercial, direccion FROM empresa WHERE id = :e").param("e", e)
                .query().singleRow();
        r.put("empresa", emp);
        return r;
    }

    public Config guardarConfig(long e, ConfigReq r) {
        Config a = config(e);
        String ambiente = r.ambiente() == null ? a.ambiente() : r.ambiente().toUpperCase();
        if (!Set.of("BETA", "PRODUCCION").contains(ambiente)) throw ApiException.badRequest("Ambiente invalido (BETA o PRODUCCION)");
        if (simulado && "PRODUCCION".equals(ambiente)) {
            throw ApiException.badRequest("El modo simulado esta activo en este servidor: no se permite el ambiente PRODUCCION");
        }
        String afectacion = r.afectacion() == null ? a.afectacion() : r.afectacion().toUpperCase();
        if (!AFECTACIONES.contains(afectacion)) throw ApiException.badRequest("Afectacion invalida (EXONERADO o GRAVADO)");
        BigDecimal tasa = r.tasaIgv() == null ? a.tasaIgv() : r.tasaIgv();
        if (tasa.signum() < 0 || tasa.compareTo(new BigDecimal("30")) > 0) throw ApiException.badRequest("Tasa de IGV invalida");
        String ubigeo = r.ubigeo() == null ? a.ubigeo() : blank(r.ubigeo());
        if (ubigeo != null && !ubigeo.matches("\\d{6}")) throw ApiException.badRequest("El ubigeo debe tener 6 digitos (INEI)");
        String codEst = r.codigoEstablecimiento() == null ? a.codigoEstablecimiento() : r.codigoEstablecimiento().trim();
        if (!codEst.matches("\\d{4}")) throw ApiException.badRequest("El codigo de establecimiento tiene 4 digitos (ej. 0000)");
        String sf = serie(r.serieFactura(), a.serieFactura(), 'F');
        String sb = serie(r.serieBoleta(), a.serieBoleta(), 'B');
        String sncf = serie(r.serieNcFactura(), a.serieNcFactura(), 'F');
        String sncb = serie(r.serieNcBoleta(), a.serieNcBoleta(), 'B');
        BigDecimal tope = r.boletaIdentificarDesde() == null ? a.boletaIdentificarDesde() : r.boletaIdentificarDesde();
        boolean auto = r.emitirAutomatico() == null ? a.emitirAutomatico() : r.emitirAutomatico();
        boolean activo = r.activo() == null ? a.activo() : r.activo();
        boolean cambioAmbiente = !ambiente.equals(a.ambiente());
        if (cambioAmbiente) activo = false; // cambiar de ambiente desactiva la emision e invalida la prueba anterior
        if (activo) validarListo(e, ubigeo, r.direccionFiscal() == null ? a.direccionFiscal() : r.direccionFiscal());
        if (activo && "PRODUCCION".equals(ambiente) && !Boolean.TRUE.equals(a.ultimaValidacionOk())) {
            throw ApiException.badRequest("Antes de activar PRODUCCION debe pasar la prueba de configuracion");
        }
        jdbc.sql("UPDATE fe_config SET activo = :act, ambiente = :amb, emitir_automatico = :auto, ubigeo = :ub, departamento = :dep, provincia = :pro, "
                        + "distrito = :dis, direccion_fiscal = :dir, codigo_establecimiento = :ce, afectacion = :af, tasa_igv = :tasa, serie_factura = :sf, "
                        + "serie_boleta = :sb, serie_nc_factura = :sncf, serie_nc_boleta = :sncb, boleta_identificar_desde = :tope, "
                        + "estado = :est, ultima_validacion_ok = IF(:reset, NULL, ultima_validacion_ok), modificado_en = NOW(3) WHERE empresa_id = :e")
                .param("act", activo ? 1 : 0).param("amb", ambiente).param("auto", auto ? 1 : 0).param("ub", ubigeo)
                .param("dep", r.departamento() == null ? a.departamento() : blank(r.departamento()))
                .param("pro", r.provincia() == null ? a.provincia() : blank(r.provincia()))
                .param("dis", r.distrito() == null ? a.distrito() : blank(r.distrito()))
                .param("dir", r.direccionFiscal() == null ? a.direccionFiscal() : blank(r.direccionFiscal()))
                .param("ce", codEst).param("af", afectacion).param("tasa", tasa).param("sf", sf).param("sb", sb).param("sncf", sncf).param("sncb", sncb)
                .param("tope", tope).param("est", activo ? "OPERATIVO" : "INCOMPLETO").param("reset", cambioAmbiente ? 1 : 0).param("e", e).update();
        audit.registrar(e, "CONFIG_FACTURACION", "fe_config", e, Map.of("ambiente", ambiente, "activo", activo, "afectacion", afectacion));
        return config(e);
    }

    private void validarListo(long e, String ubigeo, String direccionFiscal) {
        List<String> falta = faltantes(e, ubigeo, direccionFiscal);
        if (!falta.isEmpty()) throw ApiException.badRequest("No se puede activar: falta " + String.join(", ", falta));
    }

    private List<String> faltantes(long e, String ubigeo, String direccionFiscal) {
        List<String> falta = new ArrayList<>();
        String ruc = jdbc.sql("SELECT ruc FROM empresa WHERE id = :e").param("e", e).query(String.class).single();
        if (ruc == null || !ruc.matches("\\d{11}")) falta.add("RUC valido de 11 digitos en los datos de la empresa");
        if (ubigeo == null) falta.add("ubigeo");
        if (direccionFiscal == null || direccionFiscal.isBlank()) {
            String d = jdbc.sql("SELECT direccion FROM empresa WHERE id = :e").param("e", e).query(String.class).single();
            if (d == null || d.isBlank()) falta.add("direccion fiscal");
        }
        Map<String, Object> cred = jdbc.sql("SELECT usuario_sol, clave_sol_cifrada, certificado_cifrado FROM fe_credencial WHERE empresa_id = :e")
                .param("e", e).query().listOfRows().stream().findFirst().orElse(Map.of());
        if (cred.get("usuario_sol") == null || cred.get("clave_sol_cifrada") == null) falta.add("usuario y clave SOL");
        if (cred.get("certificado_cifrado") == null && !simulado) falta.add("certificado digital");
        return falta;
    }

    public void guardarCredenciales(long e, String usuarioSol, String claveSol, byte[] pfx, String claveCert) {
        config(e);
        jdbc.sql("INSERT IGNORE INTO fe_credencial (empresa_id) VALUES (:e)").param("e", e).update();
        if (usuarioSol != null && !usuarioSol.isBlank()) {
            if (!usuarioSol.trim().matches("[A-Za-z0-9]{1,20}")) throw ApiException.badRequest("Usuario SOL invalido");
            jdbc.sql("UPDATE fe_credencial SET usuario_sol = :u, modificado_en = NOW(3) WHERE empresa_id = :e").param("u", usuarioSol.trim()).param("e", e).update();
        }
        if (claveSol != null && !claveSol.isEmpty()) {
            jdbc.sql("UPDATE fe_credencial SET clave_sol_cifrada = :c, modificado_en = NOW(3) WHERE empresa_id = :e")
                    .param("c", cifrado.cifrar(claveSol)).param("e", e).update();
        }
        if (pfx != null && pfx.length > 0) {
            if (claveCert == null || claveCert.isEmpty()) throw ApiException.badRequest("Indique la contrasena del certificado");
            FirmaXml.InfoCert info;
            try {
                info = FirmaXml.info(FirmaXml.cargar(pfx, claveCert));
            } catch (IllegalArgumentException ex) {
                throw ApiException.badRequest(ex.getMessage());
            }
            if (info.vence().isBefore(LocalDate.now(SaasService.ZONA))) throw ApiException.badRequest("El certificado esta vencido (" + info.vence() + ")");
            jdbc.sql("UPDATE fe_credencial SET certificado_cifrado = :c, certificado_clave_cifrada = :k, cert_asunto = :a, cert_serie = :s, cert_vence = :v, "
                            + "modificado_en = NOW(3) WHERE empresa_id = :e")
                    .param("c", cifrado.cifrar(Base64.getEncoder().encodeToString(pfx))).param("k", cifrado.cifrar(claveCert))
                    .param("a", recortar(info.asunto(), 300)).param("s", info.serie()).param("v", info.vence()).param("e", e).update();
        }
        jdbc.sql("UPDATE fe_config SET ultima_validacion_ok = NULL, estado = 'INCOMPLETO', activo = 0 WHERE empresa_id = :e").param("e", e).update();
        audit.registrar(e, "CREDENCIALES_FACTURACION", "fe_credencial", e, Map.of("usuario", usuarioSol != null, "clave", claveSol != null, "certificado", pfx != null));
    }

    /** Prueba de configuracion sin enviar comprobantes: datos, credenciales y certificado vigente. */
    public Map<String, Object> probar(long e) {
        Config c = config(e);
        List<String> problemas = new ArrayList<>(faltantes(e, c.ubigeo(), c.direccionFiscal()));
        String detalle = null;
        Map<String, Object> cred = jdbc.sql("SELECT certificado_cifrado, certificado_clave_cifrada, cert_vence FROM fe_credencial WHERE empresa_id = :e")
                .param("e", e).query().listOfRows().stream().findFirst().orElse(Map.of());
        if (cred.get("certificado_cifrado") != null) {
            try {
                FirmaXml.Certificado cert = FirmaXml.cargar(Base64.getDecoder().decode(cifrado.descifrar((String) cred.get("certificado_cifrado"))),
                        cifrado.descifrar((String) cred.get("certificado_clave_cifrada")));
                LocalDate vence = FirmaXml.info(cert).vence();
                if (vence.isBefore(LocalDate.now(SaasService.ZONA))) problemas.add("el certificado esta vencido");
                else if (vence.isBefore(LocalDate.now(SaasService.ZONA).plusDays(30))) detalle = "El certificado vence el " + vence;
            } catch (RuntimeException ex) {
                problemas.add("no se puede leer el certificado: " + ex.getMessage());
            }
        }
        boolean ok = problemas.isEmpty();
        String texto = ok ? (detalle != null ? detalle : (simulado ? "Configuracion completa (modo simulado)" : "Configuracion completa"))
                : "Falta o falla: " + String.join("; ", problemas);
        jdbc.sql("UPDATE fe_config SET ultima_validacion = NOW(3), ultima_validacion_ok = :ok, ultima_validacion_detalle = :d, "
                        + "estado = IF(:ok2 = 0, 'ERROR', IF(activo = 1, 'OPERATIVO', 'INCOMPLETO')) WHERE empresa_id = :e")
                .param("ok", ok ? 1 : 0).param("ok2", ok ? 1 : 0).param("d", recortar(texto, 300)).param("e", e).update();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", ok);
        r.put("detalle", texto);
        r.put("problemas", problemas);
        return r;
    }

    // ------------------------------------------------------------------ Emision

    private record PagoBase(Long id, Long alumnoId, BigDecimal montoTotal, String estado, String numero) {}
    private record Linea(Long cuotaId, String descripcion, BigDecimal monto) {}

    /** Crea el comprobante (BORRADOR) de un cobro. No envia: ver enviar(). */
    public Comprobante emitir(long e, long pagoId, String tipo, ClienteReq cliente) {
        Config cfg = config(e);
        if (!cfg.activo()) throw ApiException.conflict("La facturacion electronica no esta activa para este colegio");
        String t = tipo == null ? "BOLETA" : tipo.toUpperCase();
        if (!Set.of("BOLETA", "FACTURA").contains(t)) throw ApiException.badRequest("Tipo invalido (BOLETA o FACTURA)");
        long id = tx.execute(st -> crearComprobante(e, cfg, pagoId, t, cliente));
        return obtenerDto(e, id);
    }

    private long crearComprobante(long e, Config cfg, long pagoId, String tipo, ClienteReq cl) {
        PagoBase p = jdbc.sql("SELECT id, alumno_id, monto_total, estado, numero FROM pago WHERE id = :id AND empresa_id = :e FOR UPDATE")
                .param("id", pagoId).param("e", e).query(PagoBase.class).optional().orElseThrow(() -> ApiException.notFound("Pago no encontrado"));
        if ("ANULADO".equals(p.estado())) throw ApiException.conflict("El pago esta anulado");
        Integer vigente = jdbc.sql("SELECT COUNT(*) FROM fe_comprobante WHERE pago_vigente = :p").param("p", pagoId).query(Integer.class).single();
        if (vigente != null && vigente > 0) throw ApiException.conflict("Este cobro ya tiene un comprobante electronico");
        List<Linea> lineas = jdbc.sql("SELECT d.cuota_id, c.descripcion, d.monto FROM pago_detalle d JOIN cuota c ON c.id = d.cuota_id "
                + "WHERE d.pago_id = :p ORDER BY d.id").param("p", pagoId).query(Linea.class).list();
        if (lineas.isEmpty()) throw ApiException.badRequest("El pago no tiene detalle");

        String tipoCod = "FACTURA".equals(tipo) ? "01" : "03";
        DocumentoUbl.Cliente cliente = resolverCliente(e, cfg, p, tipo, cl);
        BigDecimal tasa = cfg.tasaIgv().divide(new BigDecimal("100"));
        List<DocumentoUbl.Item> items = new ArrayList<>();
        BigDecimal gravada = BigDecimal.ZERO, exonerada = BigDecimal.ZERO, igv = BigDecimal.ZERO;
        for (Linea l : lineas) {
            BigDecimal bruto = l.monto().setScale(2, RoundingMode.HALF_UP);
            String desc = recortar(l.descripcion() == null ? "Servicio educativo" : l.descripcion(), 250);
            if ("GRAVADO".equals(cfg.afectacion())) {
                BigDecimal base = bruto.divide(BigDecimal.ONE.add(tasa), 2, RoundingMode.HALF_UP);
                BigDecimal i = bruto.subtract(base);
                items.add(new DocumentoUbl.Item("C" + l.cuotaId(), desc, BigDecimal.ONE, "ZZ",
                        bruto.divide(BigDecimal.ONE.add(tasa), 6, RoundingMode.HALF_UP), bruto, base, i, "10"));
                gravada = gravada.add(base);
                igv = igv.add(i);
            } else {
                items.add(new DocumentoUbl.Item("C" + l.cuotaId(), desc, BigDecimal.ONE, "ZZ", bruto, bruto, bruto, BigDecimal.ZERO, "20"));
                exonerada = exonerada.add(bruto);
            }
        }
        BigDecimal total = gravada.add(exonerada).add(igv);
        if (total.subtract(p.montoTotal()).abs().compareTo(new BigDecimal("0.02")) > 0) {
            throw ApiException.badRequest("El total del comprobante (" + total + ") difiere del cobro (" + p.montoTotal() + "); no se emite");
        }
        if ("BOLETA".equals(tipo) && total.compareTo(cfg.boletaIdentificarDesde()) > 0 && "0".equals(cliente.tipoDoc())) {
            throw ApiException.badRequest("Boletas mayores a S/ " + cfg.boletaIdentificarDesde() + " requieren identificar al cliente (DNI)");
        }
        String serie = "FACTURA".equals(tipo) ? cfg.serieFactura() : cfg.serieBoleta();
        return insertar(e, pagoId, tipoCod, serie, cliente, gravada, exonerada, igv, total, items, cfg.ambiente(), null, null, null);
    }

    private DocumentoUbl.Cliente resolverCliente(long e, Config cfg, PagoBase p, String tipo, ClienteReq cl) {
        if ("FACTURA".equals(tipo)) {
            if (cl == null || cl.nroDoc() == null || !cl.nroDoc().trim().matches("\\d{11}")) throw ApiException.badRequest("La factura requiere el RUC (11 digitos) del cliente");
            if (cl.nombre() == null || cl.nombre().isBlank()) throw ApiException.badRequest("La factura requiere la razon social del cliente");
            return new DocumentoUbl.Cliente("6", cl.nroDoc().trim(), recortar(cl.nombre().trim().toUpperCase(), 200), blank(cl.direccion()));
        }
        if (cl != null && cl.nroDoc() != null && !cl.nroDoc().isBlank()) {
            String td = codigoDoc(cl.tipoDoc());
            if (!docValido(td, cl.nroDoc().trim())) throw ApiException.badRequest("El documento del cliente no es valido");
            if (cl.nombre() == null || cl.nombre().isBlank()) throw ApiException.badRequest("Indique el nombre del cliente");
            return new DocumentoUbl.Cliente(td, cl.nroDoc().trim(), recortar(cl.nombre().trim().toUpperCase(), 200), blank(cl.direccion()));
        }
        // por defecto: apoderado responsable de pago del alumno
        List<Map<String, Object>> ap = jdbc.sql("SELECT a.tipo_doc, a.nro_doc, CONCAT_WS(' ', a.nombres, a.apellido_paterno, a.apellido_materno) AS nombre, a.direccion "
                + "FROM alumno_apoderado aa JOIN apoderado a ON a.id = aa.apoderado_id WHERE aa.alumno_id = :al AND a.empresa_id = :e "
                + "ORDER BY aa.es_responsable_pago DESC, aa.es_principal DESC LIMIT 1").param("al", p.alumnoId()).param("e", e).query().listOfRows();
        if (!ap.isEmpty()) {
            Map<String, Object> a = ap.get(0);
            String td = codigoDoc((String) a.get("tipo_doc"));
            String nro = a.get("nro_doc") == null ? "" : a.get("nro_doc").toString().trim();
            if (docValido(td, nro)) {
                return new DocumentoUbl.Cliente(td, nro, recortar(String.valueOf(a.get("nombre")).toUpperCase(), 200), blank((String) a.get("direccion")));
            }
        }
        return new DocumentoUbl.Cliente("0", "00000000", "CLIENTES VARIOS", null);
    }

    private static String codigoDoc(String t) {
        if (t == null) return "1";
        return switch (t.toUpperCase()) {
            case "RUC", "6" -> "6";
            case "DNI", "1" -> "1";
            case "CE", "4" -> "4";
            case "PASAPORTE", "7" -> "7";
            default -> "1";
        };
    }

    private static boolean docValido(String td, String nro) {
        return switch (td) {
            case "1" -> nro.matches("\\d{8}");
            case "6" -> nro.matches("\\d{11}");
            case "4", "7" -> nro.matches("[A-Za-z0-9]{6,15}");
            default -> false;
        };
    }

    private long insertar(long e, Long pagoId, String tipoCod, String serie, DocumentoUbl.Cliente c, BigDecimal grav, BigDecimal exo,
                          BigDecimal igv, BigDecimal total, List<DocumentoUbl.Item> items, String ambiente, Long afectadoId,
                          String motivoNota, String motivoTexto) {
        jdbc.sql("INSERT IGNORE INTO fe_correlativo (empresa_id, serie) VALUES (:e, :s)").param("e", e).param("s", serie).update();
        long ultimo = jdbc.sql("SELECT ultimo FROM fe_correlativo WHERE empresa_id = :e AND serie = :s FOR UPDATE")
                .param("e", e).param("s", serie).query(Long.class).single();
        long numero = ultimo + 1;
        jdbc.sql("UPDATE fe_correlativo SET ultimo = :n WHERE empresa_id = :e AND serie = :s").param("n", numero).param("e", e).param("s", serie).update();
        String json;
        try {
            json = mapper.writeValueAsString(items);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        LocalDateTime ahora = LocalDateTime.now(SaasService.ZONA);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO fe_comprobante (empresa_id, pago_id, tipo_codigo, serie, numero, fecha_emision, hora_emision, cliente_tipo_doc, cliente_nro_doc, "
                        + "cliente_nombre, cliente_direccion, op_gravada, op_exonerada, op_inafecta, igv, total, items_json, ambiente, estado, afectado_id, "
                        + "motivo_nota, motivo_texto, creado_por, proximo_intento) VALUES (:e, :p, :t, :s, :n, :f, :h, :ctd, :cnd, :cn, :cd, :g, :x, 0, :i, :tot, :js, "
                        + ":amb, 'BORRADOR', :af, :mn, :mt, :u, NOW(3))")
                .param("e", e).param("p", pagoId).param("t", tipoCod).param("s", serie).param("n", numero).param("f", ahora.toLocalDate())
                .param("h", ahora.toLocalTime().withNano(0)).param("ctd", c.tipoDoc()).param("cnd", c.nroDoc()).param("cn", c.nombre())
                .param("cd", c.direccion()).param("g", grav).param("x", exo).param("i", igv).param("tot", total).param("js", json)
                .param("amb", ambiente).param("af", afectadoId).param("mn", motivoNota).param("mt", motivoTexto)
                .param("u", usuarioActual()).update(kh);
        long id = kh.getKey().longValue();
        evento(id, e, "CREADO", null, "Comprobante " + serie + "-" + numero + " creado");
        audit.registrar(e, "EMITIR_COMPROBANTE", "fe_comprobante", id, Map.of("serie", serie, "numero", numero, "total", total));
        return id;
    }

    private Long usuarioActual() {
        var u = Tenant.userOrNull();
        return u == null ? null : u.id();
    }

    /** Emision automatica tras un cobro: nunca lanza excepciones ni bloquea al cajero. */
    public void emitirAutomatico(long e, long pagoId) {
        asincrono.submit(() -> {
            try {
                Config cfg = config(e);
                if (!cfg.activo() || !cfg.emitirAutomatico()) return;
                Comprobante c = emitir(e, pagoId, "BOLETA", null);
                enviar(e, c.id());
            } catch (Exception ex) {
                log.warn("Emision automatica omitida para el pago {}: {}", pagoId, ex.getMessage());
            }
        });
    }

    // ------------------------------------------------------------------ Envio y consulta

    /** Envia (o reintenta) un comprobante. Reclama la fila de forma atomica para evitar envios duplicados. */
    public Comprobante enviar(long e, long id) {
        Fila f0 = fila(e, id);
        if (!Set.of("BORRADOR", "ERROR_ENVIO").contains(f0.estado())) {
            throw ApiException.conflict("El comprobante esta en estado " + f0.estado() + " y no se puede enviar");
        }
        int reclamado = jdbc.sql("UPDATE fe_comprobante SET estado = 'ENVIANDO', intentos = intentos + 1, proximo_intento = DATE_ADD(NOW(3), INTERVAL 10 MINUTE) "
                        + "WHERE id = :id AND empresa_id = :e AND estado IN ('BORRADOR','ERROR_ENVIO')").param("id", id).param("e", e).update();
        if (reclamado == 0) throw ApiException.conflict("El comprobante ya se esta enviando");
        try {
            procesarEnvio(e, fila(e, id));
        } catch (RuntimeException ex) {
            log.error("Fallo inesperado enviando el comprobante {}", id, ex);
            marcarError(e, id, "INT", "Error interno: " + ex.getMessage(), false);
        }
        return obtenerDto(e, id);
    }

    private void procesarEnvio(long e, Fila f) {
        Config cfg = config(e);
        if (simulado && "PRODUCCION".equals(f.ambiente())) {
            marcarError(e, f.id(), "SIM", "Modo simulado con ambiente PRODUCCION: envio bloqueado", false);
            return;
        }
        Map<String, Object> cred = jdbc.sql("SELECT usuario_sol, clave_sol_cifrada, certificado_cifrado, certificado_clave_cifrada FROM fe_credencial WHERE empresa_id = :e")
                .param("e", e).query().listOfRows().stream().findFirst().orElse(Map.of());
        if (cred.get("usuario_sol") == null || cred.get("clave_sol_cifrada") == null) {
            marcarError(e, f.id(), "CFG", "Faltan las credenciales SOL", false);
            return;
        }
        String xml = f.xml();
        if (xml == null) {
            DocumentoUbl doc = documento(e, f, cfg);
            xml = UblBuilder.construir(doc);
            String hash;
            if (cred.get("certificado_cifrado") != null) {
                FirmaXml.Certificado cert;
                try {
                    cert = FirmaXml.cargar(Base64.getDecoder().decode(cifrado.descifrar((String) cred.get("certificado_cifrado"))),
                            cifrado.descifrar((String) cred.get("certificado_clave_cifrada")));
                } catch (RuntimeException ex) {
                    marcarError(e, f.id(), "CFG", "No se pudo leer el certificado: " + ex.getMessage(), false);
                    return;
                }
                FirmaXml.Firmado fx = FirmaXml.firmar(xml, cert, algoritmoFirma);
                xml = fx.xml();
                hash = fx.digestValue();
            } else if (simulado) {
                hash = sha256(xml);
            } else {
                marcarError(e, f.id(), "CFG", "Falta el certificado digital", false);
                return;
            }
            jdbc.sql("UPDATE fe_comprobante SET xml = :x, hash_firma = :h WHERE id = :id").param("x", xml).param("h", hash).param("id", f.id()).update();
        }
        String nombre = rucEmpresa(e) + "-" + f.tipoCodigo() + "-" + f.serie() + "-" + f.numero();
        SunatGateway.Acceso acc = new SunatGateway.Acceso(f.ambiente(), rucEmpresa(e), (String) cred.get("usuario_sol"), cifrado.descifrar((String) cred.get("clave_sol_cifrada")));
        SunatGateway.Respuesta r = sunat.enviar(acc, nombre, zip(nombre + ".xml", xml));
        aplicar(e, f, r, false);
    }

    /** Interpreta la respuesta de SUNAT y actualiza el estado. consulta=true cuando viene de getStatusCdr. */
    private void aplicar(long e, Fila f, SunatGateway.Respuesta r, boolean consulta) {
        boolean prod = "PRODUCCION".equals(f.ambiente());
        switch (r.resultado()) {
            case CDR -> {
                CdrParser.Cdr cdr;
                try {
                    cdr = CdrParser.leer(r.cdrZip());
                } catch (IllegalArgumentException ex) {
                    incierto(e, f, "CDR ilegible: " + ex.getMessage(), prod);
                    return;
                }
                if (cdr.rechazado()) {
                    jdbc.sql("UPDATE fe_comprobante SET estado = 'RECHAZADO', codigo_sunat = :c, mensaje_sunat = :m, cdr_zip = :z, proximo_intento = NULL WHERE id = :id")
                            .param("c", cdr.codigo()).param("m", recortar(cdr.descripcion(), 500)).param("z", r.cdrZip()).param("id", f.id()).update();
                    evento(f.id(), e, "RECHAZADO", cdr.codigo(), cdr.descripcion());
                } else if (cdr.aceptado()) {
                    boolean obs = !cdr.notas().isEmpty();
                    String msg = recortar(cdr.descripcion() + (obs ? " | " + String.join(" ; ", cdr.notas()) : ""), 500);
                    jdbc.sql("UPDATE fe_comprobante SET estado = :est, codigo_sunat = :c, mensaje_sunat = :m, cdr_zip = :z, aceptado_en = NOW(3), proximo_intento = NULL WHERE id = :id")
                            .param("est", obs ? "ACEPTADO_OBS" : "ACEPTADO").param("c", cdr.codigo()).param("m", msg).param("z", r.cdrZip()).param("id", f.id()).update();
                    evento(f.id(), e, obs ? "ACEPTADO_OBS" : "ACEPTADO", cdr.codigo(), msg);
                    if ("07".equals(f.tipoCodigo()) && "01".equals(f.motivoNota()) && f.afectadoId() != null) {
                        jdbc.sql("UPDATE fe_comprobante SET estado = 'ANULADO' WHERE id = :a AND empresa_id = :e AND estado IN ('ACEPTADO','ACEPTADO_OBS')")
                                .param("a", f.afectadoId()).param("e", e).update();
                        evento(f.afectadoId(), e, "ANULADO", null, "Anulado por la nota de credito " + f.serie() + "-" + f.numero());
                    }
                } else {
                    incierto(e, f, "CDR con codigo inesperado " + cdr.codigo(), prod);
                }
            }
            case FALLO -> {
                int cod = r.codigo() != null && r.codigo().matches("\\d+") ? Integer.parseInt(r.codigo()) : 0;
                if (cod >= 2000 && cod < 4000) {
                    jdbc.sql("UPDATE fe_comprobante SET estado = 'RECHAZADO', codigo_sunat = :c, mensaje_sunat = :m, proximo_intento = NULL WHERE id = :id")
                            .param("c", r.codigo()).param("m", recortar(r.mensaje(), 500)).param("id", f.id()).update();
                    evento(f.id(), e, "RECHAZADO", r.codigo(), r.mensaje());
                } else if (cod == 1033) {
                    // "ya fue registrado": SUNAT lo tiene; en produccion se consulta el CDR, nunca se reenvia
                    incierto(e, f, "SUNAT indica que el comprobante ya fue registrado (1033)", prod);
                } else if (consulta) {
                    evento(f.id(), e, "CONSULTA_SIN_CDR", r.codigo(), r.mensaje());
                    jdbc.sql("UPDATE fe_comprobante SET codigo_sunat = :c, mensaje_sunat = :m, proximo_intento = DATE_ADD(NOW(3), INTERVAL 5 MINUTE), "
                                    + "estado = IF(:beta = 1, 'ERROR_ENVIO', estado) WHERE id = :id")
                            .param("c", r.codigo()).param("m", recortar(r.mensaje(), 500)).param("beta", prod ? 0 : 1).param("id", f.id()).update();
                } else {
                    marcarError(e, f.id(), r.codigo(), r.mensaje(), true);
                }
            }
            case INCIERTO -> incierto(e, f, r.mensaje(), prod);
        }
    }

    private void incierto(long e, Fila f, String mensaje, boolean prod) {
        if (prod) {
            jdbc.sql("UPDATE fe_comprobante SET estado = 'PENDIENTE_CONFIRMACION', mensaje_sunat = :m, proximo_intento = DATE_ADD(NOW(3), INTERVAL 2 MINUTE) WHERE id = :id")
                    .param("m", recortar(mensaje, 500)).param("id", f.id()).update();
            evento(f.id(), e, "PENDIENTE_CONFIRMACION", null, mensaje);
        } else {
            marcarError(e, f.id(), null, mensaje, true);
        }
    }

    /** ERROR_ENVIO con espera creciente; reintentar=false deja el comprobante esperando una accion manual. */
    private void marcarError(long e, long id, String codigo, String mensaje, boolean reintentar) {
        int intentos = jdbc.sql("SELECT intentos FROM fe_comprobante WHERE id = :id").param("id", id).query(Integer.class).single();
        boolean mas = reintentar && intentos < MAX_INTENTOS;
        int espera = ESPERA_MIN[Math.min(Math.max(intentos, 1), ESPERA_MIN.length) - 1];
        jdbc.sql("UPDATE fe_comprobante SET estado = 'ERROR_ENVIO', codigo_sunat = :c, mensaje_sunat = :m, "
                        + "proximo_intento = IF(:mas = 1, DATE_ADD(NOW(3), INTERVAL :esp MINUTE), NULL) WHERE id = :id")
                .param("c", codigo).param("m", recortar(mensaje, 500)).param("mas", mas ? 1 : 0).param("esp", espera).param("id", id).update();
        evento(id, e, "ERROR_ENVIO", codigo, mensaje);
    }

    /** Consulta el CDR en SUNAT (produccion). Para PENDIENTE_CONFIRMACION o ENVIANDO atascado. */
    public Comprobante consultar(long e, long id) {
        Fila f = fila(e, id);
        if (!Set.of("PENDIENTE_CONFIRMACION", "ENVIANDO", "ERROR_ENVIO").contains(f.estado())) {
            throw ApiException.conflict("El comprobante esta en estado " + f.estado() + "; no hay nada que consultar");
        }
        if (!"PRODUCCION".equals(f.ambiente()) && !simulado) {
            throw ApiException.conflict("SUNAT solo ofrece la consulta de CDR en produccion; en beta reenvie el comprobante");
        }
        Map<String, Object> cred = jdbc.sql("SELECT usuario_sol, clave_sol_cifrada FROM fe_credencial WHERE empresa_id = :e").param("e", e)
                .query().listOfRows().stream().findFirst().orElseThrow(() -> ApiException.conflict("Faltan las credenciales SOL"));
        SunatGateway.Acceso acc = new SunatGateway.Acceso(f.ambiente(), rucEmpresa(e), (String) cred.get("usuario_sol"), cifrado.descifrar((String) cred.get("clave_sol_cifrada")));
        SunatGateway.Respuesta r = sunat.consultarCdr(acc, f.tipoCodigo(), f.serie(), f.numero());
        if (r.resultado() == SunatGateway.Resultado.INCIERTO) {
            evento(id, e, "CONSULTA_FALLIDA", null, r.mensaje());
            jdbc.sql("UPDATE fe_comprobante SET proximo_intento = DATE_ADD(NOW(3), INTERVAL 5 MINUTE) WHERE id = :id").param("id", id).update();
        } else {
            aplicar(e, f, r, true);
        }
        return obtenerDto(e, id);
    }

    /** Anula un comprobante: aceptado -> nota de credito (motivo 01); nunca aceptado -> CANCELADO. */
    public Comprobante anular(long e, long id, String motivo) {
        if (motivo == null || motivo.isBlank()) throw ApiException.badRequest("Indique el motivo de la anulacion");
        Config cfg = config(e);
        Fila f = fila(e, id);
        if ("07".equals(f.tipoCodigo())) throw ApiException.badRequest("Una nota de credito no se anula");
        switch (f.estado()) {
            case "ACEPTADO", "ACEPTADO_OBS" -> {
                Long existente = jdbc.sql("SELECT id FROM fe_comprobante WHERE afectado_id = :a AND empresa_id = :e AND estado NOT IN ('RECHAZADO','CANCELADO') LIMIT 1")
                        .param("a", id).param("e", e).query(Long.class).optional().orElse(null);
                if (existente != null) return obtenerDto(e, existente);
                if (!cfg.activo()) throw ApiException.conflict("La facturacion electronica esta desactivada");
                long ncId = tx.execute(st -> crearNota(e, cfg, f, motivo.trim()));
                return obtenerDto(e, ncId);
            }
            case "BORRADOR", "ERROR_ENVIO", "RECHAZADO" -> {
                jdbc.sql("UPDATE fe_comprobante SET estado = 'CANCELADO', proximo_intento = NULL WHERE id = :id AND estado IN ('BORRADOR','ERROR_ENVIO','RECHAZADO')")
                        .param("id", id).update();
                evento(id, e, "CANCELADO", null, motivo.trim());
                return obtenerDto(e, id);
            }
            case "ANULADO", "CANCELADO" -> throw ApiException.conflict("El comprobante ya esta " + f.estado());
            default -> throw ApiException.conflict("El comprobante esta " + f.estado() + ": consulte primero su estado en SUNAT");
        }
    }

    private long crearNota(long e, Config cfg, Fila o, String motivo) {
        List<DocumentoUbl.Item> items = leerItems(o.itemsJson());
        String serie = "01".equals(o.tipoCodigo()) ? cfg.serieNcFactura() : cfg.serieNcBoleta();
        DocumentoUbl.Cliente c = new DocumentoUbl.Cliente(o.clienteTipoDoc(), o.clienteNroDoc(), o.clienteNombre(), o.clienteDireccion());
        long id = insertar(e, null, "07", serie, c, o.opGravada(), o.opExonerada(), o.igv(), o.total(), items, o.ambiente(),
                o.id(), "01", recortar(motivo, 200));
        evento(o.id(), e, "NC_EMITIDA", null, "Nota de credito para anular: " + motivo);
        return id;
    }

    /** Llamado desde la anulacion de un cobro (misma transaccion): evita dejar comprobantes vigentes de un cobro anulado. */
    public void alAnularPago(long e, long pagoId) {
        List<Map<String, Object>> v = jdbc.sql("SELECT id, serie, numero, estado FROM fe_comprobante WHERE pago_vigente = :p AND empresa_id = :e")
                .param("p", pagoId).param("e", e).query().listOfRows();
        for (Map<String, Object> c : v) {
            String est = String.valueOf(c.get("estado"));
            if (Set.of("ACEPTADO", "ACEPTADO_OBS", "PENDIENTE_CONFIRMACION", "ENVIANDO").contains(est)) {
                throw ApiException.conflict("El cobro tiene el comprobante " + c.get("serie") + "-" + c.get("numero")
                        + " (" + est + "). Anule primero el comprobante con una nota de credito en Facturacion");
            }
            jdbc.sql("UPDATE fe_comprobante SET estado = 'CANCELADO', proximo_intento = NULL WHERE id = :id").param("id", c.get("id")).update();
            evento(((Number) c.get("id")).longValue(), e, "CANCELADO", null, "Cobro anulado");
        }
    }

    // ------------------------------------------------------------------ Reintentos (scheduler)

    /** Reintenta lo que corresponda. Pensado para ejecutarse cada minuto. */
    public int procesarPendientes() {
        int n = 0;
        // ENVIANDO atascado (el proceso murio): se trata como incierto
        List<Fila> atascados = jdbc.sql("SELECT " + COLS + " FROM fe_comprobante WHERE estado = 'ENVIANDO' AND proximo_intento < NOW(3) LIMIT 50").query(Fila.class).list();
        for (Fila f : atascados) {
            incierto(f.empresaId(), f, "Envio interrumpido (sin respuesta en 10 min)", "PRODUCCION".equals(f.ambiente()));
            n++;
        }
        List<Fila> pend = jdbc.sql("SELECT " + COLS + " FROM fe_comprobante WHERE estado = 'PENDIENTE_CONFIRMACION' AND proximo_intento <= NOW(3) LIMIT 50").query(Fila.class).list();
        for (Fila f : pend) {
            try { consultar(f.empresaId(), f.id()); n++; } catch (RuntimeException ex) { log.warn("Consulta {} fallo: {}", f.id(), ex.getMessage()); }
        }
        List<Fila> reenviar = jdbc.sql("SELECT " + COLS + " FROM fe_comprobante WHERE estado IN ('BORRADOR','ERROR_ENVIO') AND proximo_intento IS NOT NULL "
                + "AND proximo_intento <= NOW(3) AND intentos < :max ORDER BY id LIMIT 50").param("max", MAX_INTENTOS).query(Fila.class).list();
        for (Fila f : reenviar) {
            try {
                if (!config(f.empresaId()).activo()) continue;
                enviar(f.empresaId(), f.id());
                n++;
            } catch (RuntimeException ex) {
                log.warn("Reenvio {} fallo: {}", f.id(), ex.getMessage());
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ Consultas

    public List<Comprobante> listar(long e, String estado, String tipo, LocalDate desde, LocalDate hasta, String q, int limite) {
        StringBuilder sql = new StringBuilder("SELECT id, pago_id, tipo_codigo, serie, numero, fecha_emision, cliente_tipo_doc, cliente_nro_doc, cliente_nombre, "
                + "total, estado, codigo_sunat, mensaje_sunat, intentos, ambiente, afectado_id, aceptado_en, creado_en FROM fe_comprobante WHERE empresa_id = :e");
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("e", e);
        if (estado != null && !estado.isBlank()) { sql.append(" AND estado = :est"); p.put("est", estado); }
        if (tipo != null && !tipo.isBlank()) { sql.append(" AND tipo_codigo = :t"); p.put("t", tipo); }
        if (desde != null) { sql.append(" AND fecha_emision >= :d"); p.put("d", desde); }
        if (hasta != null) { sql.append(" AND fecha_emision <= :h"); p.put("h", hasta); }
        if (q != null && !q.isBlank()) {
            sql.append(" AND (cliente_nombre LIKE :q OR cliente_nro_doc LIKE :q OR CONCAT(serie, '-', numero) LIKE :q)");
            p.put("q", "%" + q.trim() + "%");
        }
        sql.append(" ORDER BY id DESC LIMIT ").append(Math.max(1, Math.min(limite, 500)));
        return jdbc.sql(sql.toString()).params(p).query(Comprobante.class).list();
    }

    /** Cobros vigentes sin comprobante electronico (para emitir en lote o manualmente). */
    public List<Map<String, Object>> pagosSinComprobante(long e, int limite) {
        return jdbc.sql("SELECT p.id, p.numero, p.fecha, p.monto_total, p.medio, CONCAT_WS(' ', a.apellido_paterno, a.apellido_materno, a.nombres) AS alumno "
                        + "FROM pago p JOIN alumno a ON a.id = p.alumno_id WHERE p.empresa_id = :e AND p.estado = 'ACTIVO' "
                        + "AND NOT EXISTS (SELECT 1 FROM fe_comprobante c WHERE c.pago_vigente = p.id) ORDER BY p.id DESC LIMIT " + Math.max(1, Math.min(limite, 300)))
                .param("e", e).query().listOfRows();
    }

    public Map<String, Object> resumen(long e) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (Map<String, Object> m : jdbc.sql("SELECT estado, COUNT(*) AS n FROM fe_comprobante WHERE empresa_id = :e GROUP BY estado").param("e", e).query().listOfRows()) {
            r.put(String.valueOf(m.get("estado")), ((Number) m.get("n")).intValue());
        }
        Integer enRiesgo = jdbc.sql("SELECT COUNT(*) FROM fe_comprobante WHERE empresa_id = :e AND tipo_codigo <> '03' "
                + "AND estado NOT IN ('ACEPTADO','ACEPTADO_OBS','ANULADO','CANCELADO','RECHAZADO') AND creado_en < DATE_SUB(NOW(), INTERVAL 48 HOUR)").param("e", e).query(Integer.class).single();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("porEstado", r);
        out.put("enRiesgo48h", enRiesgo);
        return out;
    }

    public Map<String, Object> detalle(long e, long id) {
        Fila f = fila(e, id);
        Comprobante c = obtenerDto(e, id);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("comprobante", c);
        r.put("items", leerItems(f.itemsJson()));
        r.put("opGravada", f.opGravada());
        r.put("opExonerada", f.opExonerada());
        r.put("opInafecta", f.opInafecta());
        r.put("igv", f.igv());
        r.put("clienteDireccion", f.clienteDireccion());
        r.put("motivoNota", f.motivoNota());
        r.put("motivoTexto", f.motivoTexto());
        r.put("horaEmision", f.horaEmision() == null ? null : f.horaEmision().toString());
        r.put("hash", jdbc.sql("SELECT hash_firma FROM fe_comprobante WHERE id = :id").param("id", id).query(String.class).optional().orElse(null));
        r.put("tieneXml", f.xml() != null);
        r.put("tieneCdr", jdbc.sql("SELECT COUNT(*) FROM fe_comprobante WHERE id = :id AND cdr_zip IS NOT NULL").param("id", id).query(Integer.class).single() > 0);
        r.put("leyenda", NumeroLetras.monto(f.total()));
        Map<String, Object> emp = jdbc.sql("SELECT ruc, razon_social, nombre_comercial, direccion FROM empresa WHERE id = :e").param("e", e).query().singleRow();
        Config cfg = config(e);
        r.put("emisor", Map.of("ruc", emp.get("ruc"), "razonSocial", emp.get("razon_social"),
                "nombreComercial", emp.get("nombre_comercial") == null ? "" : emp.get("nombre_comercial"),
                "direccion", cfg.direccionFiscal() != null ? cfg.direccionFiscal() : (emp.get("direccion") == null ? "" : emp.get("direccion"))));
        String qrTexto = emp.get("ruc") + "|" + f.tipoCodigo() + "|" + f.serie() + "|" + f.numero() + "|" + f.igv().setScale(2, RoundingMode.HALF_UP).toPlainString()
                + "|" + f.total().setScale(2, RoundingMode.HALF_UP).toPlainString() + "|" + f.fechaEmision() + "|" + f.clienteTipoDoc() + "|" + f.clienteNroDoc() + "|";
        r.put("qrTexto", qrTexto);
        r.put("qrSvg", QrSvg.generar(qrTexto));
        r.put("eventos", jdbc.sql("SELECT fecha, tipo, codigo, mensaje FROM fe_evento WHERE comprobante_id = :id AND empresa_id = :e ORDER BY id DESC LIMIT 50")
                .param("id", id).param("e", e).query(Evento.class).list());
        return r;
    }

    public byte[] xml(long e, long id) {
        String x = fila(e, id).xml();
        if (x == null) throw ApiException.notFound("El comprobante aun no tiene XML");
        return x.getBytes(StandardCharsets.UTF_8);
    }

    public byte[] cdr(long e, long id) {
        fila(e, id);
        byte[] z = jdbc.sql("SELECT cdr_zip FROM fe_comprobante WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e)
                .query((rs, n) -> rs.getBytes(1)).optional().orElse(null);
        if (z == null) throw ApiException.notFound("El comprobante aun no tiene CDR");
        return z;
    }

    public String nombreArchivo(long e, long id) {
        Fila f = fila(e, id);
        return rucEmpresa(e) + "-" + f.tipoCodigo() + "-" + f.serie() + "-" + f.numero();
    }

    public Map<String, Object> deCobro(long e, long pagoId) {
        List<Comprobante> l = jdbc.sql("SELECT id, pago_id, tipo_codigo, serie, numero, fecha_emision, cliente_tipo_doc, cliente_nro_doc, cliente_nombre, total, estado, "
                + "codigo_sunat, mensaje_sunat, intentos, ambiente, afectado_id, aceptado_en, creado_en FROM fe_comprobante WHERE pago_id = :p AND empresa_id = :e ORDER BY id DESC")
                .param("p", pagoId).param("e", e).query(Comprobante.class).list();
        return Map.of("comprobantes", l, "activo", config(e).activo());
    }

    // ------------------------------------------------------------------ Utilidades

    private Fila fila(long e, long id) {
        return jdbc.sql("SELECT " + COLS + " FROM fe_comprobante WHERE id = :id AND empresa_id = :e").param("id", id).param("e", e)
                .query(Fila.class).optional().orElseThrow(() -> ApiException.notFound("Comprobante no encontrado"));
    }

    private Comprobante obtenerDto(long e, long id) {
        return jdbc.sql("SELECT id, pago_id, tipo_codigo, serie, numero, fecha_emision, cliente_tipo_doc, cliente_nro_doc, cliente_nombre, total, estado, codigo_sunat, "
                + "mensaje_sunat, intentos, ambiente, afectado_id, aceptado_en, creado_en FROM fe_comprobante WHERE id = :id AND empresa_id = :e")
                .param("id", id).param("e", e).query(Comprobante.class).optional().orElseThrow(() -> ApiException.notFound("Comprobante no encontrado"));
    }

    private DocumentoUbl documento(long e, Fila f, Config cfg) {
        Map<String, Object> emp = jdbc.sql("SELECT ruc, razon_social, nombre_comercial, direccion FROM empresa WHERE id = :e").param("e", e).query().singleRow();
        String dir = cfg.direccionFiscal() != null ? cfg.direccionFiscal() : String.valueOf(emp.get("direccion"));
        DocumentoUbl.Emisor em = new DocumentoUbl.Emisor(String.valueOf(emp.get("ruc")), String.valueOf(emp.get("razon_social")),
                emp.get("nombre_comercial") == null ? null : String.valueOf(emp.get("nombre_comercial")), cfg.ubigeo(),
                nz(cfg.departamento()), nz(cfg.provincia()), nz(cfg.distrito()), dir, cfg.codigoEstablecimiento());
        DocumentoUbl.Cliente cl = new DocumentoUbl.Cliente(f.clienteTipoDoc(), f.clienteNroDoc(), f.clienteNombre(), f.clienteDireccion());
        String afTipo = null, afNum = null;
        if (f.afectadoId() != null) {
            Map<String, Object> a = jdbc.sql("SELECT tipo_codigo, serie, numero FROM fe_comprobante WHERE id = :id").param("id", f.afectadoId()).query().singleRow();
            afTipo = String.valueOf(a.get("tipo_codigo"));
            afNum = a.get("serie") + "-" + a.get("numero");
        }
        return new ConstructorComprobante(f.tipoCodigo(), f.serie(), f.numero(), f.fechaEmision(), f.horaEmision())
                .partes(em, cl)
                .lineas(leerItems(f.itemsJson()))
                .importes(f.opGravada(), f.opExonerada(), f.opInafecta(), f.igv(), f.total(), cfg.tasaIgv())
                .referencia(afTipo, afNum, f.motivoNota(), f.motivoTexto())
                .construir();
    }

    private List<DocumentoUbl.Item> leerItems(String json) {
        try {
            return mapper.readValue(json, new TypeReference<List<DocumentoUbl.Item>>() {});
        } catch (Exception ex) {
            throw new IllegalStateException("Items del comprobante ilegibles", ex);
        }
    }

    private String rucEmpresa(long e) {
        return jdbc.sql("SELECT ruc FROM empresa WHERE id = :e").param("e", e).query(String.class).single();
    }

    private void evento(long id, long e, String tipo, String codigo, String mensaje) {
        jdbc.sql("INSERT INTO fe_evento (comprobante_id, empresa_id, tipo, codigo, mensaje) VALUES (:c, :e, :t, :co, :m)")
                .param("c", id).param("e", e).param("t", tipo).param("co", codigo).param("m", recortar(mensaje, 500)).update();
    }

    private static byte[] zip(String nombreXml, String xml) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try (ZipOutputStream z = new ZipOutputStream(bo)) {
                z.putNextEntry(new ZipEntry(nombreXml));
                z.write(xml.getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
            return bo.toByteArray();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String sha256(String s) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String serie(String nueva, String actual, char inicial) {
        String s = nueva == null ? actual : nueva.trim().toUpperCase();
        if (!s.matches("[" + inicial + "][A-Z0-9]{3}")) throw ApiException.badRequest("La serie debe tener 4 caracteres y empezar con " + inicial);
        return s;
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String nz(String s) { return s == null ? "" : s; }
    private static String recortar(String s, int max) { return s == null ? null : (s.length() <= max ? s : s.substring(0, max)); }
}
