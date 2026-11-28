# Sistema de Mesa de Ayuda de TI (Service Desk — OGTI)

Proyecto integrador de la asignatura **Diseño de Sistemas de Información** (UNMSM — Facultad de Ingeniería de Sistemas e Informática, Semestre 2026-2), desarrollado bajo el marco metodológico **Agile Unified Process (AUP)** para el **Caso B: Sistema de Mesa de Ayuda de TI en entidad pública**.

Implementa un prototipo vertical (*Vertical Slice*) end-to-end del caso de uso crítico **"Registrar incidencia y escalarla automáticamente al vencer el SLA"** con **arquitectura Cliente-Servidor por Sockets TCP (NDJSON) + Desktop MVC en Java Swing (`FlatLaf 3.8`) + persistencia SQLite (WAL)**, sin arquitectura web/HTTP.

---

## Características Principales y Patrones GoF

- **Factory Method (`TicketFactory`):** Creación polimórfica de tickets según categoría (`HARDWARE`, `SOFTWARE`, `NETWORK`, `ACCESS`), cálculo automático de prioridad ITIL v4 (`Impacto × Urgencia`) y determinación contractual de fecha límite (`dueAt`).
- **Chain of Responsibility (`SupportLevelHandler`):** Escalamiento jerárquico automático e incremental entre niveles (`LEVEL_1 -> LEVEL_2 -> LEVEL_3`), con salto directo a `LEVEL_3` para incidentes `P1_CRITICAL` y control operativo `olaDueAt` por nivel.
- **Observer (`SlaBreachNotifier`):** Emisión desacoplada y tolerante a fallos de eventos de proximidad (`NEAR_BREACH`) y vencimiento (`BREACHED`) hacia múltiples canales (`ConsoleLogObserver`, `EmailAlertObserver` y `TcpBroadcastObserver` con *push* `SLA_ALERT` hacia clientes conectados).
- **Vistas Diferenciadas por Rol (Desktop MVC):**
  - **Solicitante (`REQUESTER`):** Portal del trabajador con reporte asistido, vista previa ITIL en vivo, seguimiento visual en 4 pasos y confirmación/reapertura de soluciones.
  - **Soporte N1 / N2 / N3:** Consola de misiones con KPIs de cola, tarjetas de incidencias, alerta de escalamiento previo, barra SLA en vivo, protocolo técnico y checklist operativo.
  - **Supervisor OGTI (`GLOBAL_VIEW`):** Centro de control global con KPIs consolidados, filtros por nivel/estado y consola *Observer* TCP en tiempo real.

---

## Stack Tecnológico

| Componente | Tecnología / Versión |
| :--- | :--- |
| **Lenguaje / Runtime** | Java `25.0.1` LTS |
| **Build & Dependencias** | Apache Maven `3.9.12` |
| **Interfaz Desktop** | Java Swing + `com.formdev:flatlaf:3.8` (`FlatLightLaf`) |
| **Comunicación LAN** | `java.net.ServerSocket` / `Socket` + NDJSON (`com.google.code.gson:gson:2.11.0`) |
| **Persistencia** | SQLite JDBC (`org.xerial:sqlite-jdbc:3.54.1.0`) en modo WAL |
| **Pruebas y Cobertura** | JUnit Jupiter `5.11.4` + JaCoCo `0.8.16` |

---

## Requisitos Previos

- **JDK 25** (Oracle JDK / OpenJDK 25)
- **Apache Maven 3.9+**

---

## Compilación, Pruebas y Cobertura

Ejecuta la verificación completa (compila `58` clases fuente, ejecuta `79` pruebas JUnit 5 de Caja Negra, Caja Blanca e Integración TCP/SQLite, genera el reporte JaCoCo y empaqueta el JAR ejecutable):

```powershell
mvn clean verify
```

- **JAR ejecutable generado:** `target/servicedesk-1.0.0.jar`
- **Reporte de cobertura JaCoCo:** `target/site/jacoco/index.html`

---

## Ejecución de la Simulación

### 1. Modo Demo rápido en 1 sola PC
Inicia un servidor TCP embebido (`127.0.0.1:5050`, SQLite `servicedesk-demo.db`) y abre el dashboard con selector libre de roles (`Solicitante | Soporte N1 | Soporte N2 | Soporte N3 | Vista Global OGTI`) y opción de SLA rápido en segundos (`10s`, `20s`, `30s`, `60s`):

```powershell
.\run-demo.bat
```
*(Equivalente CLI: `java -jar target\servicedesk-1.0.0.jar --demo`)*

### 2. Simulación Multi-PC en Red Local (LAN)
1. **En la PC Central (Servidor OGTI):**
   ```powershell
   .\run-server.bat
   ```
   Mostrará las direcciones IPv4 locales, el puerto TCP (`5050`), los clientes conectados y el log de eventos SLA. *(Para consola sin ventana gráfica: `java -jar target\servicedesk-1.0.0.jar --server --nogui`)*.
2. **En las PCs Cliente (Solicitante, N1, N2, N3):**
   ```powershell
   .\run-client.bat
   ```
   Selecciona la pestaña **Cliente LAN (Equipo TI)**, ingresa la IP de la PC Central, el puerto `5050` y el rol correspondiente.

Para ver todas las opciones de línea de comandos:
```powershell
java -jar target\servicedesk-1.0.0.jar --help
```

---

## Estructura del Proyecto y Documentación

```text
├── AGENTS.md                        # Especificación normativa del proyecto
├── pom.xml                          # Descriptor Maven (Java 25, Shade, JaCoCo)
├── run-demo.bat / run-server.bat / run-client.bat
├── docs/
│   ├── fase1_informe_organizacion.md    # PL Unidad I (Contexto, ITIL, ISO 25010, BPMN)
│   ├── fase2_diseno_logico.md           # PE1 (CU, Dominio, Arquitectura 4+1, UML)
│   ├── fase3_patrones_diseno.md         # PL Unidad III (GoF, GRASP/SOLID, Refactoring)
│   ├── fase4_construccion_y_pruebas.md  # PE2 (TCP/MVC, Trazabilidad 1:1, Pruebas)
│   ├── plantilla_informe_final_dsi.md   # Plantilla oficial del informe final
│   └── diagrams/                        # Diagramas PlantUML (.puml) y modelos StarUML
└── src/
    ├── main/java/pe/edu/unmsm/fisi/servicedesk/
    │   ├── domain/          # Entidades, Factory Method, Chain of Responsibility, Observer
    │   ├── application/     # DTOs y TicketService
    │   ├── infrastructure/  # SQLite WAL, Sockets TCP NDJSON, Worker y Observadores
    │   └── presentation/    # Swing MVC + FlatLaf 3.8 + Workspaces por rol
    └── test/java/pe/edu/unmsm/fisi/servicedesk/
        ├── blackbox/        # Particiones de equivalencia y BVA (40 pruebas)
        ├── whitebox/        # Cobertura de ramas en GoF y estados (38 pruebas)
        └── integration/     # E2E multi-cliente TCP + SQLite WAL (1 prueba)
```
