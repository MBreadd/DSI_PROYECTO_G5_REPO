# UNIVERSIDAD NACIONAL MAYOR DE SAN MARCOS
## FACULTAD DE INGENIERÍA DE SISTEMAS E INFORMÁTICA
### ESCUELA PROFESIONAL DE INGENIERÍA DE SISTEMAS
**Asignatura:** Diseño de Sistemas de Información (Plan 2018, Semestre 2026-2)  
**Marco Metodológico:** Agile Unified Process (AUP)  
**Proyecto:** Sistema de Mesa de Ayuda de TI (Service Desk) - Caso B  
**Documento base:** Fase de Elaboración / Diseño Lógico y Arquitectura (Consolidado PE1)

---

## 3. Análisis (Continuación)

### 3.3 Modelo de Casos de Uso

El modelo funcional formaliza las interacciones entre los actores del sistema y los servicios provistos, estructurado bajo el estándar OMG UML 2.5.1 mediante relaciones estereotipadas `<<include>>` y `<<extend>>`.

#### Catálogo General de Casos de Uso
- **CU-01:** Registrar Incidencia de TI.
- **CU-02 (Crítico / Vertical Slice):** Escalar Incidencia por Vencimiento de SLA.
- **CU-03:** Calcular Fecha Límite de SLA (`<<include>>` de CU-01).
- **CU-04:** Monitorear Vencimiento de Tickets (Iniciado por el actor sistema *Motor de Monitoreo SLA*).
- **CU-05:** Emitir Notificación de Alerta de SLA (`<<include>>` de CU-02).
- **CU-06:** Atender y Resolver Incidencia.
- **CU-07:** Consultar Estado y Trazabilidad.

*(Diagrama de Casos de Uso modelado en: `casos_de_uso.puml`)*

---

#### Especificación del Caso de Uso Crítico (Vertical Slice)

| Campo | Detalle Técnico |
| :--- | :--- |
| **Identificador** | **CU-02** |
| **Nombre** | Registrar Incidencia y Escalarla Automáticamente al Vencer SLA |
| **Actores Primarios** | Agente N1 (Mesa de Ayuda) / Servidor Público Solicitante |
| **Actores Secundarios** | Motor de Monitoreo de SLA (Sistema), Observadores de Alerta, Agente N2 / N3 |
| **Propósito** | Capturar una falla de TI, calcular su SLA contractual e iniciar atención; si el tiempo límite expira sin resolución, alertar a los observadores y transferir el ticket al siguiente escalafón de soporte de manera desatendida. |
| **Precondiciones** | 1. El servidor TCP de Service Desk (`ServiceDeskTcpServer`) se encuentra activo en el puerto `5050` y conectado a `servicedesk.db` (SQLite).<br>2. Los clientes de escritorio Swing (`MainDashboardFrame`) mantienen conexión Socket TCP activa.<br>3. Existen canales observadores registrados (`ConsoleLogObserver`, `TcpBroadcastObserver`) y la cadena `L1 -> L2 -> L3` configurada. |
| **Postcondiciones** | 1. La incidencia queda persistida en SQLite (`tickets`) con identificador único y marca temporal `dueAt` calculada.<br>2. Al verificarse el vencimiento, el estado transiciona a `ESCALATED`.<br>3. Se emiten eventos desacoplados hacia los observadores (`ConsoleLogObserver` y difusión push `SLA_ALERT` vía `TcpBroadcastObserver` sobre Sockets TCP).<br>4. El nivel asignado se incrementa a `LEVEL_2` (o `LEVEL_3`), registrando un `EscalationRecord` inmutable en `escalation_records`. |

##### Flujo Básico (Camino Feliz - Vencimiento y Escalamiento)
1. El Agente N1 o Solicitante registra la incidencia desde la interfaz Desktop Swing (`MainDashboardFrame`), cuyo controlador (`DesktopTicketController`) envía el comando `CREATE_TICKET` encapsulado en un sobre NDJSON `TcpProtocolMessage` a través de `ServiceDeskTcpClient` (Socket TCP puerto `5050`), suministrando `CreateTicketDTO` (título, descripción, categoría `HARDWARE`/`SOFTWARE`/`NETWORK`/`ACCESS`, impacto, urgencia y `requesterId`).
2. `ServiceDeskTcpServer` decodifica la trama NDJSON mediante `JsonCodec`, valida la integridad del comando y delega a `TicketService.createTicket(dto)`.
3. `TicketService` valida las reglas de negocio y resuelve la prioridad ITIL (`P1_CRITICAL`, `P2_HIGH`, `P3_MEDIUM`, `P4_LOW`) mediante la matriz de cruce `ImpactLevel x UrgencyLevel`.
4. `TicketService` selecciona la factoría especializada (`TicketFactory`) correspondiente al `TicketCategory`.
5. La factoría instancia la subclase concreta (`HardwareTicket`, `SoftwareTicket`, `NetworkTicket` o `AccessTicket`) y calcula la fecha y hora exacta de vencimiento contractual:
   $$\text{dueAt} = \text{createdAt} + \text{SLA\_Hours}(\text{categoría}, \text{prioridad})$$
6. El ticket se inicializa en estado `OPEN`, nivel `LEVEL_1` y se persiste transaccionalmente en SQLite mediante `SqliteTicketRepository.save(ticket)`.
7. `ServiceDeskTcpServer` serializa el `TicketDTO` resultante dentro de un sobre `TcpProtocolMessage.okResponse(...)` y lo retorna por el Socket TCP hacia `ServiceDeskTcpClient`, actualizando la vista Swing en el hilo EDT mediante `SwingUtilities.invokeLater`.
8. En paralelo, el trabajador concurrente `SlaSchedulerWorker` ejecuta periódicamente `TicketService.evaluateActiveTicketsSla(now)` sobre los tickets activos obtenidos desde `SqliteTicketRepository.findActiveTickets()`.
9. `TicketService` evalúa `ticket.isSlaBreached(now)` y confirma que `now.isAfter(dueAt)` (`true`).
10. `TicketService` instancia un evento inmutable `SlaBreachEvent` (tipo `BREACHED`) y lo publica a través de `SlaBreachNotifier.notifyObservers(event)` (Sujeto del patrón *Observer*).
11. Los observadores suscritos (`ConsoleLogObserver` y `TcpBroadcastObserver`) reciben `onSlaBreached(event)` y despachan las alertas: auditoría en consola/log y emisión push del mensaje `TcpProtocolMessage.event("SLA_ALERT", ...)` hacia todos los clientes Swing conectados en la red LAN.
12. `TicketService` somete el ticket a la cadena de escalamiento (`SupportLevelHandler.handle(ticket, reason, now)`).
13. `L1SupportHandler` evalúa `canHandle(ticket)` (`LEVEL_1`), ejecuta `processEscalation(...)`, eleva el nivel a `LEVEL_2`, cambia el estado a `ESCALATED` e inserta un nuevo `EscalationRecord` con motivo `"SLA_BREACH_TIMEOUT"` (o delega hacia `L2SupportHandler` / `L3SupportHandler` según el nivel actual).
14. `TicketService` persiste la actualización del ticket y su nuevo `EscalationRecord` en SQLite mediante `SqliteTicketRepository.update(ticket)`, y notifica la actualización a los clientes conectados.
15. El caso de uso finaliza exitosamente garantizando la continuidad de atención y visibilidad en tiempo real en los tableros Swing N1/N2/N3.

##### Flujos Alternos
- **A1: Resolución exitosa en Nivel 1 antes del vencimiento del SLA:**
  - En el paso 8, antes de que el reloj del sistema alcance `dueAt`, el Agente N1 toma el ticket (`TAKE_TICKET`) y registra la solución desde `MainDashboardFrame`, enviando el comando TCP `RESOLVE_TICKET` con las notas técnicas.
  - `TicketService.resolveTicket(...)` actualiza el estado a `RESOLVED` y persiste en SQLite.
  - `SlaSchedulerWorker` omite el ticket en evaluaciones posteriores (`isActive() == false`). El caso de uso finaliza.
- **A2: Escalamiento por complejidad técnica declarada (sin vencimiento previo):**
  - En el paso 8, el analista de N1 diagnostica que la incidencia requiere intervención especializada e invoca `MANUAL_ESCALATE` desde la vista Swing.
  - La cadena `SupportLevelHandler` evalúa el eslabón correspondiente y eleva el ticket a `LEVEL_2` (o de `LEVEL_2` a `LEVEL_3`) de forma inmediata manteniendo el SLA original.

##### Flujos de Excepción
- **E1: Trama TCP o payload de creación inválido:**
  - En el paso 2, si la trama NDJSON está malformada, falta algún atributo obligatorio o la categoría/impacto/urgencia es inválida, `ServiceDeskTcpServer` rechaza la operación retornando un sobre `TcpProtocolMessage.errorResponse(requestId, action, error)` con `ok = false`. El ticket no se persiste y `DesktopTicketController` muestra el error en la UI Swing sin cerrar la conexión.
- **E2: Falla en canal de notificación o desconexión de un cliente observador:**
  - En el paso 11, si un Socket cliente se desconectó abruptamente o falla un canal de notificación, `SlaBreachNotifier` / `TcpBroadcastObserver` captura la excepción internamente y registra la traza sin interrumpir ni revertir la transacción de escalamiento ni la persistencia en SQLite.

---

### 3.4 Modelo de Dominio

El Modelo Conceptual de Dominio representa las abstracciones del negocio y sus interrelaciones estructurales conforme a las directrices de Larman (2004), sin incluir métodos ni detalles de implementación tecnológica.

#### Diccionario de Clases Conceptuales
- **`Usuario` (Solicitante):** Servidor público que reporta una interrupción o degradación en sus servicios tecnológicos ante la Mesa de Ayuda.
- **`Incidencia` (Ticket):** Entidad central que encapsula el requerimiento correctivo. Mantiene su ciclo de vida (`ABIERTO`, `EN_PROCESO`, `ESCALADO`, `RESUELTO`, `CERRADO`), su categoría técnica (`HARDWARE`, `SOFTWARE`, `REDES`, `ACCESOS`) y su historial cronológico.
- **`Prioridad`:** Entidad resultante del cruce bidimensional ITIL v4 entre **Impacto** y **Urgencia**.
- **`SLA` (Acuerdo de Nivel de Servicio):** Parámetros contractuales que definen la fecha límite de resolución (`dueAt`), tiempo límite de primer contacto y umbrales de alerta temprana.
- **`NivelSoporte`:** Escalafón organizativo de atención (`NIVEL_1`, `NIVEL_2`, `NIVEL_3`) con competencias asignadas.
- **`RegistroEscalamiento`:** Instancia inmutable que documenta la transferencia entre niveles (marca de tiempo, motivo y actor/mecanismo que autoriza).
- **`AlertaSLA`:** Evento de notificación emitido ante la proximidad o infracción del tiempo contractual de resolución.

*(Diagrama de Modelo de Dominio conceptual disponible en: `modelo_dominio.puml`)*

---

## 4. Diseño (Fase de Elaboración)

### 4.1 Arquitectura de software - Vista 4+1

En observancia del estándar ISO/IEC/IEEE 42010:2011 y el modelo de Kruchten (1995), la arquitectura Cliente-Servidor TCP + Desktop Swing MVC en **Java 25 LTS** se documenta a través de cuatro vistas fundamentales integradas por el escenario de uso crítico (paquete raíz `pe.edu.unmsm.fisi.servicedesk`).

#### Vista Lógica (Logical View)
Descompone el sistema en capas cohesivas y paquetes desacoplados bajo el principio de Inversión de Dependencias (DIP):
- **`presentation` (`pe.edu.unmsm.fisi.servicedesk.presentation`):** Vista Desktop Swing multi-rol (`MainDashboardFrame`), controlador MVC (`DesktopTicketController`) y punto de entrada dual servidor/cliente (`ServiceDeskApplication`).
- **`application` (`pe.edu.unmsm.fisi.servicedesk.application`):** Puerto de servicio (`ITicketService`), coordinador de casos de uso (`TicketService`) y registros de transferencia serializables (`CreateTicketDTO`, `TicketDTO`).
- **`domain` (`pe.edu.unmsm.fisi.servicedesk.domain`):** Núcleo puro del negocio sin dependencias externas que encapsula entidades (`Ticket`, `HardwareTicket`, `SoftwareTicket`, `NetworkTicket`, `AccessTicket`, `EscalationRecord`), enumeraciones ITIL (`TicketCategory`, `ImpactLevel`, `UrgencyLevel`, `PriorityLevel`, `TicketStatus`, `SupportLevel`), factorías GoF (`TicketFactory` y concretas, `CreateTicketData`), cadena de soporte GoF (`SupportLevelHandler`, `L1SupportHandler`, `L2SupportHandler`, `L3SupportHandler`, `EscalationResult`), mecanismo Observer GoF (`ISlaSubject`, `ISlaObserver`, `SlaBreachNotifier`, `SlaBreachEvent`, `SlaAlertType`) y el puerto de persistencia (`ITicketRepository`).
- **`infrastructure` (`pe.edu.unmsm.fisi.servicedesk.infrastructure`):** Adaptadores de red TCP NDJSON (`TcpProtocolMessage`, `JsonCodec`, `ServiceDeskTcpServer`, `ServiceDeskTcpClient`), adaptadores de persistencia (`SqliteTicketRepository` sobre `servicedesk.db`, `InMemoryTicketRepository` para pruebas), observadores concretos (`ConsoleLogObserver`, `TcpBroadcastObserver`) y trabajador temporal (`SlaSchedulerWorker`).

*(Diagrama de Vista Lógica disponible en: `docs/diagrams/vista_logica.puml`)*

#### Vista de Procesos (Process View)
Aborda la concurrencia, sincronización de flujos y comunicación en tiempo de ejecución sobre la JVM 25:
- **Hilo Aceptador TCP y Pool de Trabajadores (`ServiceDeskTcpServer`):** Un hilo servidor escucha en `ServerSocket(5050)` y despacha cada conexión entrante en un hilo trabajador dedicado (Thread-per-client / Worker Pool) leyendo comandos NDJSON línea por línea de forma segura y concurrente.
- **Event Dispatch Thread (EDT) en Cliente Swing:** `MainDashboardFrame` y `DesktopTicketController` ejecutan operaciones de red TCP fuera del hilo gráfico y actualizan tablas, contadores SLA y alertas en el EDT estrictamente mediante `SwingUtilities.invokeLater(...)`, garantizando una interfaz fluida sin congelamientos.
- **Hilo Lector Asíncrono en `ServiceDeskTcpClient`:** Lee continuamente el flujo de entrada del Socket TCP diferenciando respuestas correlacionadas por `requestId` (`TYPE_RESPONSE`) de eventos push asíncronos (`TYPE_EVENT`, acción `SLA_ALERT` / `TICKET_UPDATED`).
- **Worker Concurrente (`SlaSchedulerWorker`):** Temporizador desacoplado (`ScheduledExecutorService`) que evalúa periódicamente los tickets activos en `TicketService`, notifica al `SlaBreachNotifier` y difunde alertas `SLA_ALERT` por TCP hacia todos los clientes conectados sin bloquear el despacho de comandos.

*(Diagrama de Vista de Procesos disponible en: `docs/diagrams/vista_procesos.puml`)*

#### Vista de Desarrollo (Development View)
Define la estructura modular del código fuente Java 25 y Maven (`pom.xml`):
- **Regla de Dependencia:** La capa `domain` no posee dependencias externas (ni Swing, ni Gson, ni JDBC). `application` depende únicamente de `domain`. `presentation` e `infrastructure` dependen de las capas internas mediante Inversión de Dependencias (DIP).
- **Organización de Paquetes Maven:**
  - `src/main/java/pe/edu/unmsm/fisi/servicedesk/presentation/`: `ServiceDeskApplication.java`, `MainDashboardFrame.java`, `DesktopTicketController.java`.
  - `src/main/java/pe/edu/unmsm/fisi/servicedesk/application/`: `dto/` (`CreateTicketDTO.java`, `TicketDTO.java`) y `services/` (`ITicketService.java`, `TicketService.java`).
  - `src/main/java/pe/edu/unmsm/fisi/servicedesk/domain/`: `entities/`, `enums/`, `factory/`, `chain/`, `observer/`, `repositories/`.
  - `src/main/java/pe/edu/unmsm/fisi/servicedesk/infrastructure/`: `network/` (`TcpProtocolMessage.java`, `JsonCodec.java`, `ServiceDeskTcpServer.java`, `ServiceDeskTcpClient.java`), `persistence/` (`SqliteTicketRepository.java`, `InMemoryTicketRepository.java`), `observers/` (`ConsoleLogObserver.java`, `TcpBroadcastObserver.java`) y `workers/` (`SlaSchedulerWorker.java`).
  - `src/test/java/pe/edu/unmsm/fisi/servicedesk/`: Pruebas unitarias de caja blanca y caja negra con **JUnit 5** y cobertura **JaCoCo**.

*(Diagrama de Vista de Desarrollo disponible en: `docs/diagrams/vista_desarrollo.puml`)*

#### Vista Física / Despliegue (Physical View)
Modela la topología física multi-PC en la red LAN institucional de la OGTI:
- **Estaciones Cliente TI en Red LAN (4 perfiles operativos):** Equipos de escritorio ejecutando el artefacto `servicedesk-1.0.0.jar --client` sobre JVM 25 (`MainDashboardFrame` + `DesktopTicketController` + `ServiceDeskTcpClient`) para los roles **Solicitante**, **Agente N1**, **Agente N2** y **Agente N3**.
- **Servidor Central OGTI (Host On-Premise LAN):** Proceso JVM 25 ejecutando `servicedesk-1.0.0.jar --server` con `ServiceDeskTcpServer` escuchando en el **Puerto TCP 5050** (protocolo **NDJSON** UTF-8), orquestando `TicketService`, los patrones GoF y el hilo concurrente `SlaSchedulerWorker`.
- **Subsistema de Persistencia Relacional:** Base de datos embebida **SQLite (`servicedesk.db`)** accedida mediante `sqlite-jdbc` desde `SqliteTicketRepository` en el mismo host servidor para garantizar atomicidad ACID y baja latencia.

*(Diagrama de Vista de Despliegue disponible en: `docs/diagrams/vista_despliegue.puml`)*

#### Escenarios (+1)
El escenario central que articula y conecta las cuatro vistas es el **CU-02 (Escalamiento automático por vencimiento de SLA)**:
1. Desde una Estación Cliente (**Vista Física**), el usuario envía `CREATE_TICKET` desde `MainDashboardFrame` / `DesktopTicketController` a través de `ServiceDeskTcpClient` hacia `ServiceDeskTcpServer` en el puerto `TCP 5050` (**Vista de Procesos**).
2. Los paquetes organizados bajo `pe.edu.unmsm.fisi.servicedesk` (**Vista de Desarrollo**) canalizan el DTO hacia `TicketService` y `TicketFactory` (**Vista Lógica**), calculando `dueAt` y persistiendo el registro en `SqliteTicketRepository` (`servicedesk.db`).
3. El hilo `SlaSchedulerWorker` (**Vista de Procesos**) detecta la expiración (`now > dueAt`), dispara `SlaBreachNotifier` (*Observer*) para emitir `SLA_ALERT` vía `TcpBroadcastObserver` hacia los clientes Swing (`SwingUtilities.invokeLater`), y delega a `SupportLevelHandler` (*Chain of Responsibility*) para escalar el ticket de N1 a N2/N3 y actualizar `servicedesk.db`.

---

#### Justificación de Decisiones Arquitectónicas y Tácticas (SEI / ADD)
Conforme a la metodología de Bass, Clements y Kazman (SEI):
- **Tácticas para Rendimiento (RNF-01: $P_{95} \le 200\text{ ms}$ en `CREATE_TICKET`):**
  - *Cálculo estático anticipado:* La factoría calcula la fecha absoluta `dueAt` al crear el ticket, permitiendo verificaciones de vencimiento en $\mathcal{O}(1)$ (`currentTime.isAfter(dueAt)`).
  - *Protocolo binario/texto ligero (NDJSON sobre TCP persistente):* Se evita la sobrecarga de cabeceras y handshakes por petición utilizando conexiones Socket TCP reutilizables y serialización compacta en 1 línea (`JsonCodec`), junto con consultas parametrizadas e índices en `servicedesk.db` (SQLite).
- **Tácticas para Disponibilidad (RNF-02: Uptime $\ge 99.5\%$):**
  - *Aislamiento de excepciones en observadores:* Cada observador (`ConsoleLogObserver`, `TcpBroadcastObserver`) captura fallos de I/O o sockets cerrados evitando que se interrumpa la transacción de escalamiento ni el almacenamiento en SQLite.
  - *Degradación elegante:* El fallo o desconexión de un cliente Swing no detiene la transferencia de soporte en la cadena de responsabilidad ni la operación de los demás puestos en red LAN.
- **Tácticas para Mantenibilidad y Testeabilidad (RNF-03 / RNF-04):**
  - *Encapsulamiento de variaciones:* Nuevas categorías de tickets o niveles de soporte se agregan extendiendo `TicketFactory` / `SupportLevelHandler` sin modificar el código cliente (principio Abierto/Cerrado).
  - *Inyección de dependencias y doble repositorio:* `TicketService` recibe `ITicketRepository` por constructor, permitiendo alternar entre `SqliteTicketRepository` (producción) e `InMemoryTicketRepository` (pruebas unitarias rápidas en JUnit 5 + JaCoCo).

---

### 4.2 Diagrama de clases de diseño

A diferencia del modelo conceptual de dominio, el Diagrama de Clases de Diseño formaliza la implementación orientada a objetos en **Java 25 LTS** y UML 2.5.1 dentro del paquete raíz `pe.edu.unmsm.fisi.servicedesk`, detallando métodos, tipos de datos estrictos, visibilidad (`+`, `-`, `#`) y distinguiendo agregaciones de composiciones.

#### Estructura y Patrones Implementados
1. **Presentación y Transporte TCP:**
   - `MainDashboardFrame` (Vista Swing MVC) y `DesktopTicketController` (Controlador MVC).
   - `ServiceDeskTcpClient` y `ServiceDeskTcpServer` operando mediante tramas NDJSON `TcpProtocolMessage` y `JsonCodec`.
2. **Aplicación (`application`):**
   - Interfaz `ITicketService` implementada por `TicketService`.
   - Récords `CreateTicketDTO` y `TicketDTO` (con `fromEntity(Ticket, Instant)`).
3. **Jerarquía Polimórfica (Factory Method):**
   - Clase abstracta `Ticket` con atributos privados (`id`, `code`, `title`, `description`, `requesterId`, `category`, `impact`, `urgency`, `priority`, `createdAt`, `dueAt`, `olaDueAt`, `status`, `currentLevel`, `assignedAgent`, `resolutionNotes`, `resolvedAt`, `nearBreachNotified`, `escalationHistory`).
   - Especializaciones: `HardwareTicket`, `SoftwareTicket`, `NetworkTicket`, `AccessTicket`.
   - Creadores: `TicketFactory` (abstracta) y factorías concretas `HardwareTicketFactory`, `SoftwareTicketFactory`, `NetworkTicketFactory`, `AccessTicketFactory` consumiendo `CreateTicketData`.
4. **Cadena de Escalamiento (Chain of Responsibility):**
   - Clase base abstracta `SupportLevelHandler` con referencia `#nextHandler: SupportLevelHandler` y método `+handle(ticket: Ticket, reason: String, now: Instant): EscalationResult`.
   - Eslabones concretos: `L1SupportHandler`, `L2SupportHandler` y `L3SupportHandler`.
5. **Mecanismo de Alertas (Observer):**
   - Interfaz `ISlaSubject` implementada por `SlaBreachNotifier`.
   - Interfaz `ISlaObserver` con método `+onSlaBreached(event: SlaBreachEvent): void`, implementada por `ConsoleLogObserver` y `TcpBroadcastObserver`.
6. **Capa de Persistencia y Monitoreo:**
   - Interfaz `ITicketRepository` (`save`, `update`, `findById`, `findAll`, `findActiveTickets`, `nextSequenceNumber`).
   - Implementaciones concretas `SqliteTicketRepository` (producción en `servicedesk.db`) e `InMemoryTicketRepository` (pruebas unitarias).
   - Trabajador concurrente `SlaSchedulerWorker`.

*(Diagrama de Clases de Diseño detallado disponible en: `docs/diagrams/clases_diseno.puml`)*

---

### 4.3 Diagramas de secuencia

Conforme a la especificación OMG UML 2.5.1 y el estándar ISO/IEC/IEEE 42010:2011, el modelado dinámico formaliza la colaboración temporal y el intercambio de mensajes entre los objetos del sistema durante la ejecución del Caso de Uso Crítico (**CU-02: Registrar incidencia y escalarla automáticamente al vencer SLA**) sobre **Sockets TCP (NDJSON)** y **Desktop Swing MVC**.

La interacción se estructura aplicando el análisis de robustez (Jacobson et al., 1999) mediante la separación de responsabilidades en objetos de **Frontera** (`<<boundary>>`), **Control** (`<<control>>`) y **Entidad** (`<<entity>>`), articulados armónicamente con los tres patrones de diseño GoF obligatorios (*Factory Method*, *Observer* y *Chain of Responsibility*).

*(Diagrama de Secuencia del Caso de Uso Crítico modelado en PlantUML: `docs/diagrams/secuencia_cu02_tcp.puml`)*

#### 4.3.1 Catálogo de Líneas de Vida Participantes

| Clasificador / Línea de Vida | Estereotipo / Rol | Responsabilidad en la Interacción Dinámica |
| :--- | :---: | :--- |
| **`Agente N1 / Solicitante`** | Actor | Interactúa con la interfaz Desktop Swing para registrar y supervisar incidencias. |
| **`:MainDashboardFrame`** | `<<boundary>>` | Vista Swing MVC; captura el formulario del incidente y renderiza actualizaciones/alertas en el EDT (`SwingUtilities.invokeLater`). |
| **`:DesktopTicketController`** | `<<control>>` | Controlador Swing MVC; construye `CreateTicketDTO` y delega el envío sin bloquear el hilo gráfico. |
| **`:ServiceDeskTcpClient`** | `<<boundary>>` | Adaptador cliente Socket TCP; envía tramas NDJSON `REQUEST` (`CREATE_TICKET`) y recibe respuestas y eventos push `SLA_ALERT`. |
| **`:ServiceDeskTcpServer`** | `<<boundary>>` | Adaptador servidor Socket TCP (puerto `5050`); decodifica `TcpProtocolMessage`, invoca la capa de aplicación y gestiona conexiones LAN. |
| **`:TicketService`** | `<<control>>` | Orquestador de la lógica de aplicación; coordina la factoría, el repositorio SQLite, el notificador y la cadena de escalamiento. |
| **`:TicketFactory`** | `<<creator>>` (GoF) | Factoría especializada; resuelve `PriorityLevel` ITIL y calcula analíticamente `dueAt` e instancia la subclase concreta de `Ticket`. |
| **`:Ticket`** | `<<entity>>` | Instancia de dominio; encapsula estado (`OPEN`, `ESCALATED`), evalúa `isSlaBreached(now)` y ejecuta `escalate(...)`. |
| **`:SqliteTicketRepository`** | `<<repository>>` | Puerto de infraestructura SQLite; garantiza persistencia ACID en `servicedesk.db` (`save`, `update`, `findActiveTickets`). |
| **`:SlaSchedulerWorker`** | `<<worker>>` | Proceso daemon concurrente; dispara la evaluación periódica de vencimiento sobre los tickets activos. |
| **`:SlaBreachNotifier`** | `<<subject>>` (GoF) | Sujeto emisor de eventos; gestiona suscriptores y despacha `SlaBreachEvent` ante proximidad o infracción de SLA. |
| **`:ConsoleLogObserver`** | `<<observer>>` (GoF) | Observador concreto; escribe la traza de auditoría en consola/log del servidor. |
| **`:TcpBroadcastObserver`** | `<<observer>>` (GoF) | Observador concreto; difunde tramas `TcpProtocolMessage.event("SLA_ALERT", ...)` por TCP a todos los clientes Swing conectados. |
| **`:L1SupportHandler`** | `<<handler>>` (GoF) | Eslabón inicial de la cadena; evalúa el ticket en `LEVEL_1` y escala a `LEVEL_2` (o delega al siguiente eslabón). |
| **`:L2SupportHandler`** | `<<handler>>` (GoF) | Eslabón intermedio; atiende tickets en `LEVEL_2` y escala a `LEVEL_3` cuando corresponde. |
| **`:L3SupportHandler`** | `<<handler>>` (GoF) | Eslabón terminal; gestiona incidentes en `LEVEL_3` o registra el tope jerárquico de escalamiento. |

#### 4.3.2 Descripción Cronológica de la Interacción por Fases

##### Fase I: Recepción Swing MVC, Transporte TCP y Creación Polimórfica (Sincrónica)
1. El `Agente N1 / Solicitante` ingresa los datos del incidente en `:MainDashboardFrame` y presiona registrar.
2. `:DesktopTicketController` valida campos básicos, arma `CreateTicketDTO` y solicita a `:ServiceDeskTcpClient` el envío de la acción `CREATE_TICKET` mediante `TcpProtocolMessage.request(requestId, "CREATE_TICKET", payload)`.
3. `:ServiceDeskTcpClient` serializa la trama en formato NDJSON (1 línea) y la transmite por el Socket TCP hacia `:ServiceDeskTcpServer` (puerto `5050`).
4. `:ServiceDeskTcpServer` decodifica la trama con `JsonCodec` y delega la llamada a `:TicketService.createTicket(dto)`.
5. `:TicketService` selecciona la factoría concreta `:TicketFactory` correspondiente a la categoría, resuelve la prioridad ITIL (`ImpactLevel x UrgencyLevel`), instancia la subclase concreta (`HardwareTicket`, `SoftwareTicket`, `NetworkTicket` o `AccessTicket`) y calcula:
   $$\text{dueAt} = \text{createdAt} + \text{SLA\_Hours}(\text{categoría}, \text{prioridad})$$
6. `:TicketService` persiste la entidad invocando `save(ticket)` sobre `:SqliteTicketRepository` (`servicedesk.db`), convierte el resultado a `TicketDTO` y retorna a `:ServiceDeskTcpServer`.
7. `:ServiceDeskTcpServer` responde con `TcpProtocolMessage.okResponse(requestId, "CREATE_TICKET", ticketDtoJson)` hacia `:ServiceDeskTcpClient`, y `:DesktopTicketController` refresca `:MainDashboardFrame` vía `SwingUtilities.invokeLater`.

##### Fase II: Monitoreo Concurrente y Detección de Infracción (Asíncrona - `loop`)
8. En segundo plano, `:SlaSchedulerWorker` ejecuta periódicamente `evaluateActiveTicketsSla(Instant.now())` sobre `:TicketService`.
9. `:TicketService` consulta `findActiveTickets()` en `:SqliteTicketRepository`.
10. Para cada ticket activo, `:TicketService` evalúa `isSlaBreached(now)` (`now.isAfter(dueAt)`).

##### Fase III: Despacho Concurrente de Eventos y Push TCP (Patrón Observer - `alt` / `par` / `opt`)
11. Al cumplirse `[now > dueAt]`, `:TicketService` crea un `SlaBreachEvent` (`SlaAlertType.BREACHED`) e invoca `notifyObservers(event)` en `:SlaBreachNotifier`.
12. Mediante un fragmento concurrente (`par`), `:SlaBreachNotifier` invoca `onSlaBreached(event)` sobre los observadores suscritos:
    - `:ConsoleLogObserver` registra la alerta en el log de auditoría del servidor.
    - `:TcpBroadcastObserver` construye `TcpProtocolMessage.event("SLA_ALERT", eventJson)` y lo transmite por Socket TCP hacia los `:ServiceDeskTcpClient` conectados en la LAN, los cuales actualizan el panel de alertas de `:MainDashboardFrame` vía `SwingUtilities.invokeLater`.
    - *Fragmento opcional (`opt`):* Si ocurre una excepción de red o socket cerrado en un cliente, el observador aísla el fallo y continúa sin interrumpir el flujo de escalamiento.

##### Fase IV: Delegación y Escalamiento Jerárquico (Patrón Chain of Responsibility)
13. Concluidas las alertas, `:TicketService` invoca `handle(ticket, "SLA_BREACH_TIMEOUT", now)` sobre el primer eslabón `:L1SupportHandler`.
14. `:L1SupportHandler` verifica `canHandle(ticket)`. Si está en `LEVEL_1`, ejecuta `processEscalation(...)` llamando a `ticket.escalate(LEVEL_2, ...)` y actualiza el estado a `ESCALATED`. Si el nivel ya es superior (`alt`), delega a `:L2SupportHandler` (que escala a `LEVEL_3`) o a `:L3SupportHandler`.
15. El `EscalationResult` retorna a `:TicketService`, quien invoca `update(ticket)` sobre `:SqliteTicketRepository` para persistir el nuevo nivel y el `EscalationRecord` en `servicedesk.db`, emitiendo la actualización hacia los clientes Swing.

#### 4.3.3 Justificación de Fragmentos Combinados (UML 2.5.1)

El diagrama `docs/diagrams/secuencia_cu02_tcp.puml` implementa rigurosamente los siguientes operadores de interacción combinada:
- **`loop` (Ciclo de Evaluación Temporal):** Modela el sondeo periódico de `:SlaSchedulerWorker` y la iteración sobre los tickets activos recuperados de SQLite.
- **`alt` (Bifurcación de Integridad / Vencimiento / Nivel):** Evalúa la validez de la trama TCP (`[trama válida]` vs `[error de validación]`), la condición de vencimiento `[now > dueAt]`, y el enrutamiento en la cadena `L1 -> L2 -> L3`.
- **`par` (Notificación Paralela a Observadores):** Modela la difusión simultánea hacia `:ConsoleLogObserver` y `:TcpBroadcastObserver` (push `SLA_ALERT` hacia clientes Swing) sin bloquear la lógica transaccional.
- **`opt` (Contingencia ante Fallos de I/O / Red):** Encapsula el manejo aislado de excepciones cuando un cliente TCP se desconecta durante el broadcast de alertas.

---

### 4.4 Diagrama de estados (Ciclo de Vida del Ticket)

El comportamiento reactivo de la entidad central `Ticket` se formaliza mediante una máquina de estados finitos (FSM) bajo el estándar OMG UML 2.5.1, modelando las transiciones válidas, eventos desencadenantes, condiciones de guarda y acciones de entrada/salida.

*(Diagrama de Estados modelado en: `diagrama_estados_ticket.puml` / `diagrama_estados_ticket.mdj` y exportado en `Diagrama de Estados - Ciclo de Vida del Ticket de TI.svg`)*

#### 4.4.1 Estados Formales del Ticket de TI
- **`ABIERTO`:** Estado inicial tras la recepción formal. *Acción de entrada:* asignación al pool de soporte Nivel 1 e inicio del cronómetro contractual de SLA.
- **`EN_PROCESO`:** El ticket es tomado por un especialista (`tomarTicket()`), quien inicia el diagnóstico y ejecuta las acciones técnicas correctivas.
- **`ESCALADO`:** Estado crítico alcanzado cuando se vence el SLA o por derivación técnica fundada. *Acción de entrada:* notificación a los observadores (`SlaBreachNotifier`), registro inmutable en el historial y reasignación al pool del escalafón superior (`NIVEL_2` o `NIVEL_3`).
- **`RESUELTO`:** Las acciones técnicas han restablecido el servicio. Se notifica al solicitante y se apertura la ventana de conformidad (48 horas).
- **`CERRADO`:** Estado terminal definitivo. Se archiva la incidencia tras la confirmación de conformidad del usuario o por timeout de inactividad (48h), consolidando las métricas de cumplimiento de SLA.

#### 4.4.2 Matriz de Transiciones y Guardas

| Estado Origen | Evento / Disparador | Condición de Guarda | Acción / Efecto Resultante | Estado Destino |
| :--- | :--- | :--- | :--- | :--- |
| `[*]` (Inicio) | `registrarIncidencia()` | Payload válido | `inicializar dueAt y nivel=N1` | `ABIERTO` |
| `ABIERTO` | `tomarTicket()` | `[agenteDisponible]` | `iniciarDiagnostico()` | `EN_PROCESO` |
| `ABIERTO` | `vencimientoSLA()` | `[tiempoActual > dueAt]` | `notificarObservadores() / delegar N2` | `ESCALADO` |
| `EN_PROCESO` | `registrarSolucion()` | `[servicioRestablecido]` | `notificarSolicitante()` | `RESUELTO` |
| `EN_PROCESO` | `vencimientoSLA()` | `[tiempoActual > dueAt]` | `notificarObservadores() / delegar N2` | `ESCALADO` |
| `EN_PROCESO` | `derivarManual()` | `[complejidadSuperada]` | `registrarMotivo() / delegar N2` | `ESCALADO` |
| `ESCALADO` | `tomarTicket()` | `[agenteN2_o_N3_Acepta]` | `reasignarOperador()` | `EN_PROCESO` |
| `ESCALADO` | `vencimientoSLA()` | `[nivel == NIVEL_2]` | `notificarObservadores() / delegar N3` | `ESCALADO` |
| `RESUELTO` | `confirmarConformidad()` | `[usuarioConforme]` | `archivarTicket() / metricasSLA()` | `CERRADO` |
| `RESUELTO` | `rechazarConformidad()` | `[fallaPersiste]` | `reabrirIncidencia()` | `EN_PROCESO` |
| `CERRADO` | — | — | — | `[*]` (Fin) |

---

### 4.5 Patrones de diseño aplicados

En cumplimiento de las especificaciones de `AGENTS.md` y las buenas prácticas de la ingeniería de software orientada a objetos (Larman, 2004; Gamma et al., 1994), se incorporan tres patrones GoF justificados mediante principios SOLID y patrones GRASP (desarrollados en detalle en `docs/fase3_patrones_diseno.md`):

| Patrón GoF | Clasificación | Problema Específico que Resuelve | Principio GRASP / SOLID Satisfecho | Clase(s) del Dominio donde se Aplica |
| :--- | :---: | :--- | :--- | :--- |
| **Factory Method** | Creacional | Creación rígida de tickets con lógica condicional engorrosa (`if/switch`). Permite instanciar subtipos (`Hardware`, `Software`, `Network`, `Access`) encapsulando el cálculo dinámico del SLA contractual y protocolo de atención. | **Polimorfismo (GRASP)**<br>**Abierto/Cerrado - OCP (SOLID)** | `TicketFactory`<br>`HardwareTicketFactory`<br>`SoftwareTicketFactory`<br>`NetworkTicketFactory`<br>`AccessTicketFactory` |
| **Chain of Responsibility** | Comportamiento | Acoplamiento excesivo entre quien solicita el escalamiento y el nivel de soporte que lo procesa. Permite desacoplar el emisor del receptor encadenando secuencialmente `N1 -> N2 -> N3`. | **Bajo Acoplamiento (GRASP)**<br>**Responsabilidad Única - SRP (SOLID)** | `SupportLevelHandler`<br>`L1SupportHandler`<br>`L2SupportHandler`<br>`L3SupportHandler` |
| **Observer** | Comportamiento | Acoplamiento entre el motor de monitoreo de SLAs y los canales de notificación (consola/log y difusión TCP `SLA_ALERT` hacia clientes Swing), evitando que la falla de un canal detenga el escalamiento. | **Alta Cohesión (GRASP)**<br>**Inversión de Dependencias - DIP (SOLID)** | `ISlaSubject`<br>`ISlaObserver`<br>`SlaBreachNotifier`<br>`ConsoleLogObserver`<br>`TcpBroadcastObserver` |

---

### 4.6 Diagrama de componentes y despliegue

Conforme a los lineamientos de la arquitectura de software descrita bajo ISO/IEC/IEEE 42010:2011 y la notación OMG UML 2.5.1, la estructura modular del sistema se formaliza mediante un **Diagrama de Componentes**. Este artefacto modela las piezas autónomas y reutilizables que integran la solución Cliente-Servidor TCP + Desktop Swing MVC, especificando contractualmente sus **interfaces provistas** (*provided interfaces* o *lollipops* `-()`) y sus **interfaces requeridas** (*required interfaces* o *sockets* `..()`).

Esta descomposición modular garantiza una estricta aplicación del **Principio de Inversión de Dependencias (DIP)** de SOLID y una arquitectura basada en **Puertos y Adaptadores**, aislando las reglas de negocio del dominio frente a los detalles de interfaz Swing, sockets TCP y almacenamiento en SQLite.

*(Diagrama de Componentes modelado en: `docs/diagrams/diagrama_componentes.puml`)*

#### 4.6.1 Catálogo de Componentes e Interfaces del Sistema

| Componente | Capa Arquitectónica | Interfaz Provista (*Lollipop*) | Interfaz Requerida (*Socket*) | Rol y Responsabilidad Técnica |
| :--- | :---: | :---: | :---: | :--- |
| **`Desktop Swing MVC View`** (`MainDashboardFrame`, `DesktopTicketController`) | Presentación Cliente | — | `ITicketTcpProtocol` | Interfaz gráfica multi-rol (Solicitante, N1, N2, N3) conectada al servidor central vía `ServiceDeskTcpClient`. |
| **`Servidor TCP de Tickets`** (`ServiceDeskTcpServer`) | Red / Frontera Servidor | `ITicketTcpProtocol` | `ITicketService` | Adaptador primario de entrada por Socket TCP (`5050`); recibe tramas NDJSON (`TcpProtocolMessage`), valida esquemas y traduce respuestas/eventos. |
| **`Servicio de Aplicación de Tickets`** (`TicketService`) | Aplicación | `ITicketService` | `TicketFactory`<br>`SupportLevelHandler`<br>`ISlaSubject`<br>`ITicketRepository` | Núcleo coordinador; orquesta los casos de uso del Service Desk sin contaminarse con Swing, TCP ni JDBC. |
| **`Motor de Creación (TicketFactory)`** | Dominio (GoF) | `TicketFactory` | — | Encapsula la inicialización polimórfica de subclases de `Ticket` y el cálculo analítico de `dueAt` e `olaDueAt`. |
| **`Cadena de Escalamiento (SupportLevelHandler)`** | Dominio (GoF) | `SupportLevelHandler` | — | Implementa la jerarquía `L1 -> L2 -> L3` y evalúa las reglas de transferencia técnica de los tickets. |
| **`Publicador de Alertas (SlaBreachNotifier)`** | Dominio (GoF) | `ISlaSubject` | `ISlaObserver` | Implementa el patrón Observer; administra el registro de suscriptores y desacopla la emisión de `SlaBreachEvent`. |
| **`Entidades del Dominio (Ticket & Types)`** | Dominio | — | — | Contiene los modelos ricos (`Ticket`, `HardwareTicket`, `SoftwareTicket`, `NetworkTicket`, `AccessTicket`, `EscalationRecord`) y reglas ITIL. |
| **`Repositorio SQLite`** (`SqliteTicketRepository`) | Infraestructura | `ITicketRepository` | — | Adaptador de persistencia relacional secundario sobre `servicedesk.db` mediante `sqlite-jdbc` (acompañado por `InMemoryTicketRepository` para pruebas). |
| **`Adaptadores de Notificación`** (`ConsoleLogObserver`, `TcpBroadcastObserver`) | Infraestructura | `ISlaObserver` | `ServiceDeskTcpServer` (broadcast) | Adaptadores de salida secundarios que registran logs en consola y difunden alertas push `SLA_ALERT` vía TCP hacia clientes Swing. |
| **`Worker de Monitoreo de SLA`** (`SlaSchedulerWorker`) | Infraestructura | — | `ITicketService` | Hilo daemon periódico que invoca `evaluateActiveTicketsSla(now)` sobre la capa de aplicación. |

#### 4.6.2 Mecanismo de Acoplamiento y Flujo de Interconexión

La interconexión de componentes se fundamenta en los siguientes principios de ingeniería de software:

1. **Aislamiento Absoluto del Dominio:**  
   Los componentes de dominio (`TicketFactory`, `SupportLevelHandler`, `SlaBreachNotifier` y las entidades `Ticket`) operan en un nivel de abstracción puro en Java 25. No poseen dependencias hacia Swing, Gson, `java.net.Socket` ni `sqlite-jdbc`.
2. **Coordinación Mediante Puertos de Aplicación:**  
   El componente `TicketService` provee `ITicketService` hacia los adaptadores de entrada (`ServiceDeskTcpServer` y `SlaSchedulerWorker`) y consume los contratos del dominio e infraestructura (`ITicketRepository`).
3. **Sustituibilidad y Bajo Acoplamiento (Lollipop & Socket):**  
   Dado que `SqliteTicketRepository` e `InMemoryTicketRepository` implementan el mismo contrato `ITicketRepository`, las pruebas unitarias operan en memoria a máxima velocidad mientras que el despliegue en red LAN persiste de forma durable en `servicedesk.db` sin cambiar una sola línea de `TicketService` ni del dominio.

#### 4.6.3 Topología de Despliegue Físico Integrada

En concordancia con la **Vista Física** (Sección 4.1), el sistema se compila con Maven en un artefacto ejecutable único (`servicedesk-1.0.0.jar`) sobre **Java 25 LTS**:

- **Nodos Cliente en Red LAN:** Múltiples estaciones de trabajo (`Solicitante`, `N1`, `N2`, `N3`) ejecutan `java -jar servicedesk-1.0.0.jar --client`, lanzando la vista Desktop Swing MVC (`MainDashboardFrame`) y manteniendo una conexión Socket TCP persistente hacia el servidor central.
- **Nodo Servidor Central OGTI:** Ejecuta `java -jar servicedesk-1.0.0.jar --server` exponiendo el **Puerto TCP 5050** (`ServiceDeskTcpServer`) con intercambio NDJSON UTF-8 (`TcpProtocolMessage` + `JsonCodec`), ejecutando el monitoreo `SlaSchedulerWorker` y persistiendo en **SQLite (`servicedesk.db`)**.
