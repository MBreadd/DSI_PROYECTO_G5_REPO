# UNIVERSIDAD NACIONAL MAYOR DE SAN MARCOS
## FACULTAD DE INGENIERÍA DE SISTEMAS E INFORMÁTICA
### ESCUELA PROFESIONAL DE INGENIERÍA DE SISTEMAS
**Asignatura:** Diseño de Sistemas de Información (Plan 2018, Ciclo VI, Semestre 2026-2)  
**Marco Metodológico:** Agile Unified Process (AUP)  
**Proyecto:** Sistema de Mesa de Ayuda de TI (Service Desk) - Caso B  
**Documento base:** Fase de Construcción / Modelo de Interacciones, Prototipo y Pruebas (PE2)

---

## 5. Arquitectura Cliente-Servidor TCP y Prototipo (Fase de Construcción)

### 5.1 Arquitectura Cliente-Servidor TCP y MVC Seleccionada

En estricto cumplimiento de la restricción académica que excluye el uso de arquitectura web y protocolo HTTP/REST, el prototipo vertical implementa una **Arquitectura Cliente-Servidor sobre Sockets TCP puros** combinada con **Desktop MVC en Java Swing** y **Arquitectura en Capas Limpia** en el servidor.

1. **Capa de Transporte LAN (`java.net.ServerSocket` / `Socket` + NDJSON):**
   - El servidor (`ServiceDeskTcpServer`) escucha en el puerto TCP `5050` sobre todas las interfaces de red (`0.0.0.0`), permitiendo conectar simultáneamente múltiples estaciones cliente en la red local (Solicitante, Soporte N1, Soporte N2, Soporte N3).
   - Se utiliza el protocolo **NDJSON (Newline-Delimited JSON)** en UTF-8 (`TcpProtocolMessage` + `JsonCodec`), donde cada trama ocupa una línea delimitada por `\n`. Esto habilita comunicación bidireccional persistente sobre un único socket por cliente: peticiones síncronas (`REQUEST`/`RESPONSE` correlacionadas por `requestId`) y notificaciones *push* asíncronas (`EVENT`: `SLA_ALERT`, `TICKET_UPDATED`).
2. **Patrón Desktop MVC (`Java Swing` + `FlatLaf 3.8`):**
   - **Modelo:** Entidades ricas de dominio (`Ticket` y subclases), DTOs inmutables (`TicketDTO`, `CreateTicketDTO`) y estado de rol activo (`DesktopTicketController.UserRole`).
   - **Vista (Diferenciada por Rol):** `ConnectionDialog` y `MainDashboardFrame` con `CardLayout` y Look & Feel moderno (`FlatLightLaf`), conmutando dinámicamente entre **3 espacios de trabajo especializados**:
     - `RequesterWorkspacePanel` (*Portal del Trabajador*, azul `#1D4ED8`): reporte con vista previa ITIL en vivo, seguimiento visual en 4 pasos y confirmación/reapertura al resolverse.
     - `SupportWorkspacePanel` (*Consola de Misiones N1/N2/N3* estilo *IT Simulator*, teal/ámbar/púrpura): tarjetas de cola por nivel, ficha de expediente con barra SLA en vivo, alerta de escalamiento previo, protocolo técnico y checklist operativo.
     - `SupervisorWorkspacePanel` (*Centro de Control Global OGTI*, slate `#1E293B`): KPIs globales, filtros por nivel/estado y consola *Observer* TCP en tiempo real.
   - **Controlador:** `DesktopTicketController`, encargado de filtrar vistas según rol, ejecutar operaciones TCP en `SwingWorker` sin bloquear el interfaz gráfico (*EDT*) y propagar eventos recibidos al dashboard.
3. **Alineación con Atributos de Calidad (ISO/IEC 25010):**
   - **Rendimiento (RNF-01):** Conexiones TCP persistentes y serialización NDJSON sin sobrecarga de cabeceras HTTP, garantizando latencias locales inferiores a $200\text{ ms}$.
   - **Disponibilidad (RNF-02):** Persistencia transaccional en **SQLite WAL** (`PRAGMA journal_mode=WAL; PRAGMA busy_timeout=5000;`), aislamiento de excepciones por observador y worker en segundo plano (`SlaSchedulerWorker`).
   - **Mantenibilidad (RNF-03 / RNF-04):** Núcleo de dominio desacoplado e independiente de Swing, TCP y SQLite mediante puertos (`ITicketRepository`, `ISlaSubject`, `ISlaObserver`, `ITicketService`).

---

### 5.2 Alcance del prototipo implementado

#### 5.2.1 Casos de Uso Cubiertos (*Vertical Slice*)
- **CU-01 / CU-03:** Registro de incidencias (`CREATE_TICKET`) vía `TicketFactory`, cálculo automático de prioridad ITIL v4 y fecha límite contractual (`dueAt`), con soporte opcional de `simulationSlaSeconds` para demostraciones en tiempo real.
- **CU-02 / CU-04 / CU-05 (Crítico):** Detección automática de proximidad (`NEAR_BREACH`) y vencimiento (`BREACHED`) por `SlaSchedulerWorker` o verificación bajo demanda (`VERIFY_SLA`), notificación multicanal vía *Observer* (`ConsoleLogObserver`, `EmailAlertObserver`, `TcpBroadcastObserver` con push `SLA_ALERT`) y escalamiento jerárquico vía *Chain of Responsibility* (`L1SupportHandler` $\rightarrow$ `L2SupportHandler` $\rightarrow$ `L3SupportHandler`).
- **CU-06 / CU-07:** Atención del ciclo de vida completo en red LAN (`TAKE_TICKET`, `MANUAL_ESCALATE`, `RESOLVE_TICKET`, `CLOSE_TICKET`, `REOPEN_TICKET`, `SIMULATE_EXPIRE`, `LIST_TICKETS`, `GET_TICKET`).

#### 5.2.2 Stack Tecnológico Verificado
| Capa / Función | Tecnología / Biblioteca | Versión Verificada |
| :--- | :--- | :---: |
| **Lenguaje y JVM** | Java LTS (Oracle JDK) | `25.0.1` |
| **Gestor de Construcción** | Apache Maven | `3.9.12` |
| **Interfaz Gráfica Desktop** | Java Swing + FlatLaf (`FlatLightLaf`) | JDK 25 + `3.8` |
| **Transporte Cliente-Servidor** | `java.net.ServerSocket` / `Socket` (NDJSON) | Integrado en JDK 25 |
| **Serialización JSON** | Google Gson (`JsonCodec` con `TypeAdapter<Instant>`) | `2.11.0` |
| **Persistencia Relacional** | SQLite JDBC (`org.xerial:sqlite-jdbc`) en modo WAL | `3.54.1.0` |
| **Pruebas Automatizadas** | JUnit Jupiter (`junit-jupiter`) | `5.11.4` |
| **Cobertura de Código** | JaCoCo (`jacoco-maven-plugin`) | `0.8.16` |
| **Empaquetado Distribuible** | Maven Shade Plugin (`servicedesk-1.0.0.jar`) | `3.6.0` |

#### 5.2.3 Matriz de Trazabilidad 1:1 (RF $\rightarrow$ CU $\rightarrow$ Diseño UML $\rightarrow$ Código Java $\rightarrow$ Pruebas)

| Requisito | Caso de Uso | Clase / Interfaz UML (4.2) | Implementación Java (`pe.edu.unmsm.fisi.servicedesk`) | Verificación Automatizada |
| :--- | :---: | :--- | :--- | :--- |
| **RF-01** | CU-01 | `TicketController`, `CreateTicketDTO`, `TicketService` | `DesktopTicketController`, `CreateTicketDTO`, `ServiceDeskTcpServer`, `TicketService.createTicket` | `BlackBoxSlaTest` (`ValidEquivalencePartitions`, `InvalidEquivalencePartitions`) |
| **RF-02** | CU-01 / CU-03 | `TicketFactory` y concretas, `Ticket` y subclases | `TicketFactory`, `HardwareTicketFactory`, `SoftwareTicketFactory`, `NetworkTicketFactory`, `AccessTicketFactory`, `Ticket`, `HardwareTicket`, `SoftwareTicket`, `NetworkTicket`, `AccessTicket` | `WhiteBoxPatternsTest` (`TicketFactoryBranches`), `BlackBoxSlaTest` |
| **RF-03** | CU-02 / CU-04 | `Ticket.isSlaBreached`, `SlaSchedulerWorker` | `Ticket.isSlaBreached`, `Ticket.isNearSlaBreach`, `Ticket.isOlaBreached`, `TicketService.evaluateActiveTicketsSla`, `SlaSchedulerWorker` | `BlackBoxSlaTest` (`SlaBoundaryValueAnalysis`), `TcpLanAndSqliteIntegrationTest` |
| **RF-04** | CU-02 / CU-05 | `ISlaSubject`, `ISlaObserver`, `SlaBreachNotifier`, `SlaBreachEvent` | `ISlaSubject`, `ISlaObserver`, `SlaBreachNotifier`, `SlaBreachEvent`, `ConsoleLogObserver`, `EmailAlertObserver`, `TcpBroadcastObserver` | `WhiteBoxPatternsTest` (`ObserverBranches`), `TcpLanAndSqliteIntegrationTest` |
| **RF-05** | CU-02 | `SupportLevelHandler`, `L1/L2/L3SupportHandler`, `EscalationRecord` | `SupportLevelHandler`, `L1SupportHandler`, `L2SupportHandler`, `L3SupportHandler`, `EscalationRecord`, `EscalationResult` | `WhiteBoxPatternsTest` (`ChainOfResponsibilityBranches`), `TcpLanAndSqliteIntegrationTest` |
| **RF-06** | CU-06 / CU-07 | `ITicketRepository`, `SqliteTicketRepository`, `TicketDTO` | `ITicketRepository`, `SqliteTicketRepository`, `InMemoryTicketRepository`, `TicketDTO`, `MainDashboardFrame` | `WhiteBoxPatternsTest` (`TicketLifecycleAndServiceBranches`), `TcpLanAndSqliteIntegrationTest` |

---

### 5.3 Evidencia de implementación y Guía de Simulación

#### 5.3.1 Estructura del Proyecto
```text
Sistema de Mesa de Ayuda de TI/
├── pom.xml
├── run-server.bat
├── run-client.bat
├── run-demo.bat
├── docs/
│   ├── diagrams/                         # Modelos .puml y exportados
│   ├── fase1_informe_organizacion.md     # PL Unidad I
│   ├── fase2_diseno_logico.md            # PE1 Diseño Lógico 4+1
│   ├── fase3_patrones_diseno.md          # PL Unidad III Patrones GoF
│   ├── fase4_construccion_y_pruebas.md   # PE2 Construcción y Pruebas
│   └── plantilla_informe_final_dsi.md
├── src/main/java/pe/edu/unmsm/fisi/servicedesk/
│   ├── domain/
│   │   ├── enums/        (TicketCategory, ImpactLevel, UrgencyLevel, PriorityLevel, TicketStatus, SupportLevel)
│   │   ├── entities/     (Ticket, HardwareTicket, SoftwareTicket, NetworkTicket, AccessTicket, EscalationRecord)
│   │   ├── factory/      (CreateTicketData, TicketFactory, Hardware/Software/Network/AccessTicketFactory)
│   │   ├── chain/        (EscalationResult, SupportLevelHandler, L1/L2/L3SupportHandler)
│   │   ├── observer/     (SlaAlertType, SlaBreachEvent, ISlaObserver, ISlaSubject, SlaBreachNotifier)
│   │   └── repositories/ (ITicketRepository)
│   ├── application/
│   │   ├── dto/          (CreateTicketDTO, TicketDTO)
│   │   └── services/     (ITicketService, TicketService)
│   ├── infrastructure/
│   │   ├── persistence/  (SqliteTicketRepository, InMemoryTicketRepository)
│   │   ├── notification/ (ConsoleLogObserver, EmailAlertObserver, TcpBroadcastObserver)
│   │   ├── worker/       (SlaSchedulerWorker)
│   │   └── network/      (JsonCodec, TcpProtocolMessage, ServiceDeskTcpServer, ServiceDeskTcpClient)
│   └── presentation/
│       ├── controller/   (DesktopTicketController)
│       ├── view/         (ConnectionDialog, MainDashboardFrame, CreateTicketModalDialog, RequesterWorkspacePanel, SupportWorkspacePanel, SupervisorWorkspacePanel)
│       ├── view/components/ (UiTheme, RoundedCardPanel, BadgeLabel, KpiCardPanel, SlaProgressBar, TicketCardCellRenderer, SlaTimeFormatter)
│       └── ServiceDeskApplication.java
├── src/test/java/pe/edu/unmsm/fisi/servicedesk/
│   ├── blackbox/         (BlackBoxSlaTest.java)
│   ├── whitebox/         (WhiteBoxPatternsTest.java)
│   └── integration/      (TcpLanAndSqliteIntegrationTest.java)
└── target/servicedesk-1.0.0.jar
```

#### 5.3.2 Guía de Ejecución en Simulación Empresarial (Red LAN y Modo Demo)
1. **Compilar y empaquetar (una sola vez):**
   ```powershell
   mvn clean verify
   ```
   Genera el artefacto autónomo `target/servicedesk-1.0.0.jar` (sin dependencias externas en tiempo de ejecución aparte de Java 25).
2. **Escenario A — Simulación Multi-PC en Red Local (Equipo TI completo):**
   - **PC Central (Servidor OGTI):** Ejecutar `run-server.bat` (o `java -jar target\servicedesk-1.0.0.jar --server`). La consola visual muestra las direcciones **IPv4 locales** detectadas, el puerto TCP (`5050`), los clientes conectados y los eventos de SLA en tiempo real.
   - **PCs Cliente (Solicitante, Soporte N1, N2 y N3):** Ejecutar `run-client.bat` en cada equipo, ingresar la IP de la PC Central, puerto `5050`, nombre del operador y rol inicial (`Solicitante`, `Soporte N1`, `Soporte N2`, `Soporte N3` o `Vista Global OGTI`).
   - *Flujo demostrable:* El Solicitante registra una incidencia (pudiendo activar *SLA rápido de simulación* de 10s o 20s); al expirar el reloj, el servidor emite `SLA_ALERT` vía TCP hacia todas las PCs conectadas y escala automáticamente el ticket hacia N2 o N3 según la matriz ITIL.
3. **Escenario B — Modo Demo / Pruebas Rápidas en 1 sola PC:**
   - Ejecutar `run-demo.bat` (o `java -jar target\servicedesk-1.0.0.jar --demo`). Inicia el servidor embebido + cliente conectado localmente, permitiendo alternar instantáneamente de rol desde el selector superior (`Solicitante | Soporte N1 | Soporte N2 | Soporte N3 | Vista Global OGTI`) y usar el botón **Simular Vencimiento SLA**.

---

## 6. Pruebas de software

### 6.1 Plan de pruebas
- **Alcance:** Validación integral de las reglas ITIL v4, fronteras temporales del SLA, lógica interna de los 3 patrones GoF, persistencia SQLite y comunicación Cliente-Servidor TCP multi-cliente.
- **Herramientas:** JUnit Jupiter `5.11.4`, Maven Surefire `3.5.2` y JaCoCo `0.8.16`.
- **Criterios de Aceptación:**
  - $100\%$ de casos ejecutados sin fallos ni omisiones (`Failures = 0`, `Errors = 0`, `Skipped = 0`).
  - Cobertura de ramas (*branch coverage*) $\ge 90\%$ en `domain.factory` y `domain.chain` (RNF-04).
  - Cobertura de líneas (*line coverage*) $\ge 85\%$ en la capa `domain` (RNF-04).

---

### 6.2 Casos de prueba — Caja negra (`BlackBoxSlaTest.java`)

Diseñados mediante **Partición de Equivalencia** (datos válidos/inválidos en creación de incidencias) y **Análisis de Valores Límite (BVA)** sobre la frontera temporal exacta de expiración del SLA ($T - 1\text{ s}$, $T$, $T + 1\text{ s}$) y umbrales de alerta temprana ($75\%$, $80\%$, $85\%$).

| ID | Técnica | Entrada / Condición Evaluada | Resultado Esperado | Resultado Obtenido | Estado |
| :--- | :---: | :--- | :--- | :--- | :---: |
| **CN-01** | Partición Válida | Creación de tickets válidos en las 4 categorías (`HARDWARE`, `SOFTWARE`, `NETWORK`, `ACCESS`) con normalización de mayúsculas/espacios | Ticket creado en `OPEN` y `LEVEL_1`, código `INC-xxxx`, `dueAt` calculado según categoría y prioridad | Cumplido (5/5 casos aprobados) | **Pasó** |
| **CN-02** | Partición Inválida | DTO nulo, `now` nulo, `title`/`description`/`requesterId` vacíos o en blanco; `category`/`impact`/`urgency` nulos o desconocidos | Lanzamiento estricto de `IllegalArgumentException` sin persistir datos | Cumplido (29/29 variaciones aprobadas) | **Pasó** |
| **CN-03** | BVA Vencimiento ($T - 1\text{ s}$) | Evaluación `ticket.isSlaBreached(dueAt.minusSeconds(1))` | Retorna `false` (SLA aún vigente en el segundo previo) | `false` | **Pasó** |
| **CN-04** | BVA Vencimiento ($T$ exacto) | Evaluación `ticket.isSlaBreached(dueAt)` en el instante límite | Retorna `false` (límite cerrado permitido; no vencido hasta excederlo) | `false` | **Pasó** |
| **CN-05** | BVA Vencimiento ($T + 1\text{ s}$) | Evaluación `ticket.isSlaBreached(dueAt.plusSeconds(1))` | Retorna `true` (infracción contractual detectada) | `true` | **Pasó** |
| **CN-06** | BVA Alerta Temprana | Evaluación `isNearSlaBreach` justo antes y justo en el umbral ($75\%$ P1/P2, $80\%$ P3, $85\%$ P4), más estado resuelto o ya notificado | `false` antes del umbral / si ya notificado / si resuelto; `true` al alcanzar el porcentaje | Cumplido (todos los umbrales verificados) | **Pasó** |

---

### 6.3 Casos de prueba — Caja blanca (`WhiteBoxPatternsTest.java`)

Orientados a la cobertura de ramas de decisión y caminos independientes sobre los patrones GoF, máquina de estados de `Ticket` y reglas de negocio de `TicketService`.

| Método / Componente Analizado | Caminos y Ramas Evaluadas | Casos |
| :--- | :--- | :---: |
| `TicketFactory` y concretas | Selección `forCategory` (4 categorías + `null`), las 9 celdas de la matriz `ImpactLevel × UrgencyLevel`, `calculateDefaultSlaHours` y `getSupportProtocol` en las 4 subclases × 4 prioridades, rama `simulationSlaSeconds > 0` vs `null`/$\le 0$. | 28 |
| `SupportLevelHandler` (`L1/L2/L3`) | Camino `L1 -> L2` (P2/P3/P4), salto directo `L1 -> L3` (`P1_CRITICAL`), delegación `L2 -> L3`, terminal `L3` (`escalated = false`), `nextHandler == null`, ajuste mínimo `MIN_SIMULATION_OLA` y argumentos inválidos. | 6 |
| `SlaBreachNotifier` | `attach` (duplicados ignorados, `null` rechazado), `detach`, despacho múltiple (`ConsoleLogObserver`, `EmailAlertObserver`) y aislamiento ante `RuntimeException` lanzada por un observador defectuoso. | 1 |
| `Ticket` y `TicketService` | Transiciones válidas (`OPEN -> IN_PROGRESS -> ESCALATED -> IN_PROGRESS -> RESOLVED -> IN_PROGRESS [reopen] -> RESOLVED -> CLOSED`), excepciones de estado inválido, `verifyAndEscalateTicket` (sin vencer, `NEAR_BREACH`, `BREACHED`, inactivo, inexistente), `manualEscalate`, `simulateSlaExpiration`, `listTicketsByLevel`, `UserRole.fromCli`, `TicketDTO.fromEntity`. | 3 |

#### Métricas Reales de Cobertura JaCoCo (`target/site/jacoco/jacoco.xml`)

| Paquete | Líneas Cubiertas / Totales | Cobertura de Líneas | Ramas Cubiertas / Totales | Cobertura de Ramas | Meta RNF-04 |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `domain/factory` | $64 / 64$ | **100.00%** | $21 / 21$ | **100.00%** | $\ge 90\%$ ramas (**Superado**) |
| `domain/chain` | $57 / 57$ | **100.00%** | $17 / 18$ | **94.44%** | $\ge 90\%$ ramas (**Superado**) |
| `domain/observer` | $23 / 23$ | **100.00%** | $6 / 6$ | **100.00%** | $\ge 85\%$ líneas (**Superado**) |
| `domain/entities` | $146 / 152$ | **96.05%** | $54 / 60$ | **90.00%** | $\ge 85\%$ líneas (**Superado**) |
| `domain/enums` | $34 / 36$ | **94.44%** | $0 / 0$ | **100.00%** | $\ge 85\%$ líneas (**Superado**) |
| **Total Capa `domain`** | **$324 / 332$** | **97.59%** | **$98 / 105$** | **93.33%** | **$\ge 85\%$ líneas (Superado)** |
| `application/services` | $129 / 132$ | **97.73%** | $36 / 38$ | **94.74%** | Alta cobertura |
| `application/dto` | $26 / 26$ | **100.00%** | $0 / 0$ | **100.00%** | Alta cobertura |
| `infrastructure/persistence` | $223 / 266$ | **83.83%** | $42 / 74$ | **56.76%** | Cubierto E2E |
| `infrastructure/notification` | $43 / 47$ | **91.49%** | $3 / 7$ | **42.86%** | Cubierto E2E |
| `infrastructure/worker` | $29 / 36$ | **80.56%** | $6 / 16$ | **37.50%** | Cubierto E2E |
| `infrastructure/network` | $266 / 409$ | **65.04%** | $87 / 184$ | **47.28%** | Cubierto E2E |

*(Nota: Los paquetes `presentation/view` y `ServiceDeskApplication` corresponden a vistas Swing interactivas verificadas manualmente en ejecución de escritorio).*

---

### 6.4 Resultados, Integración LAN/SQLite y Gestión de Defectos

#### 6.4.1 Prueba de Integración End-to-End (`TcpLanAndSqliteIntegrationTest.java`)
- **Escenario ejecutado:** Levanta `ServiceDeskTcpServer` en puerto efímero sobre loopback (`127.0.0.1`), `SqliteTicketRepository` con archivo SQLite temporal en modo WAL y `SlaSchedulerWorker` con intervalo de 1 segundo; conecta simultáneamente **2 clientes TCP independientes** (`Solicitante` y `Agente N2`).
- **Verificación observada:**
  1. Cliente 1 registra ticket `HARDWARE` (`MEDIUM`/`HIGH` $\rightarrow$ `P2_HIGH`) con `simulationSlaSeconds = 2`.
  2. Una segunda instancia de `SqliteTicketRepository` consulta la base de datos y confirma la persistencia real en SQLite.
  3. Al transcurrir el umbral y expirar el SLA, el servidor emite por consola (`[SLA-CONSOLE]`), email simulado (`[SLA-SMTP]`) y push TCP (`TcpBroadcastObserver`), recibiendo Cliente 2 la alerta `SLA_ALERT` (`BREACHED`).
  4. El ticket escala automáticamente `LEVEL_1 -> LEVEL_2` en estado `ESCALATED`, persistiendo el `EscalationRecord` (`reason = "SLA_BREACH_TIMEOUT"`) en SQLite.
  5. Cliente 2 completa el flujo de atención (`takeTicket`, `resolveTicket`, `closeTicket`) y `ping()`.

#### 6.4.2 Resumen Métrico de Ejecución (`mvn clean verify`)
- **Total de pruebas ejecutadas:** **79** (`BlackBoxSlaTest`: 40, `WhiteBoxPatternsTest`: 38, `TcpLanAndSqliteIntegrationTest`: 1).
- **Aprobadas:** **79 (100%)**.
- **Fallidas / Errores / Omitidas:** **0 / 0 / 0**.
- **Artefacto compilado y verificado:** `target/servicedesk-1.0.0.jar` (`java -jar target/servicedesk-1.0.0.jar --help` finalizado con código `0`).

#### 6.4.3 Registro de Defectos Prevenidos y Resueltos en Construcción

| ID | Defecto / Riesgo Técnico | Causa Raíz | Solución Aplicada | Estado |
| :--- | :--- | :--- | :--- | :---: |
| **DEF-01** | Falla de serialización de `java.time.Instant` en Java 25 con Gson | Restricción de módulos JPMS sobre reflexión de `java.time.Instant` (`InaccessibleObjectException`) | Implementación de `TypeAdapter<Instant>` ISO-8601 explícito en `JsonCodec` | **Cerrado** |
| **DEF-02** | Riesgo de doble salto instantáneo `N1 -> N2 -> N3` en el mismo ciclo del worker | Reutilización del `dueAt` original vencido para evaluar también el nivel N2 | Introducción de marca temporal operativa independiente `olaDueAt` por nivel en `Ticket.escalate(...)` | **Cerrado** |
| **DEF-03** | Error potencial de firma inválida en Uber-JAR generado por `maven-shade-plugin` | Inclusión de archivos `META-INF/*.SF/.DSA/.RSA` de dependencias firmadas | Exclusión de firmas `META-INF/*.SF`, `*.DSA`, `*.RSA` en la configuración del descriptor `shade` en `pom.xml` | **Cerrado** |
