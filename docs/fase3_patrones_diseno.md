# UNIVERSIDAD NACIONAL MAYOR DE SAN MARCOS

## FACULTAD DE INGENIERÍA DE SISTEMAS E INFORMÁTICA

### ESCUELA PROFESIONAL DE INGENIERÍA DE SISTEMAS

**Asignatura:** Diseño de Sistemas de Información (Plan 2018, Semestre 2026-2)  
**Marco Metodológico:** Agile Unified Process (AUP)  
**Proyecto:** Sistema de Mesa de Ayuda de TI (Service Desk) - Caso B  
**Entregable:** PL Unidad III — Catálogo Formal de Patrones de Diseño (GoF), Justificación GRASP/SOLID y Refactoring Evidenciado

---

## 1. Identificación del Problema Real de Diseño en el Service Desk

En el contexto operativo de la **Oficina General de Tecnologías de la Información (OGTI)**, el prototipo vertical implementa la gestión integral de incidencias de TI sobre **Java 25 LTS**, comunicación **Cliente-Servidor TCP (NDJSON)**, interfaz **Desktop Swing MVC** y persistencia **SQLite (`servicedesk.db`)**.

Un diseño ingenuo (*naive*) o monolítico concentraría en `TicketService` (o en un único procesador TCP) toda la lógica de creación de tickets, cálculo de SLAs ITIL, escalamiento jerárquico entre niveles y notificación hacia consola y sockets clientes. En un entorno real de mesa de ayuda con cuatro categorías técnicas (`HARDWARE`, `SOFTWARE`, `NETWORK`, `ACCESS`), tres niveles operativos (`LEVEL_1`, `LEVEL_2`, `LEVEL_3`) y difusión en tiempo real por red LAN, dicha aproximación produce **tres problemas estructurales severos**:

1. **Creación Rígida y Acoplada por Categoría (*Switch Statement / God Method*):**
   Cada tipo de incidencia exige un protocolo de soporte diferente y un cálculo específico de vencimiento (`dueAt` y `olaDueAt`) según la matriz ITIL `ImpactLevel x UrgencyLevel`. Instanciar directamente `new Ticket(...)` dentro de `TicketService` mediante un `switch (category)` obliga a modificar la capa de aplicación cada vez que la OGTI incorpora una nueva categoría (por ejemplo, `CLOUD` o `TELEPHONY`), violando el Principio Abierto/Cerrado (OCP).
2. **Lógica de Escalamiento Jerárquico Frágil (*Conditional Complexity / Tight Coupling*):**
   Cuando el trabajador concurrente `SlaSchedulerWorker` detecta el vencimiento del SLA (`now.isAfter(dueAt)`) o un agente N1/N2 solicita escalamiento manual desde `MainDashboardFrame`, codificar la transición mediante condicionales anidados (`if (level == LEVEL_1) ... else if (level == LEVEL_2) ...`) acopla al cliente invocador con las reglas internas de cada grupo técnico y dificulta reordenar o extender eslabones (ej. un futuro Nivel 4 de proveedores).
3. **Notificación Rígida y Riesgo de Caída en Cascada (*Shotgun Surgery / Fragile I/O*):**
   Si `TicketService` invocara directamente a `System.out.println(...)` y a `ServiceDeskTcpServer.broadcastEvent(...)` dentro de la transacción de evaluación de SLA, el dominio quedaría contaminado por detalles de infraestructura de red TCP. Peor aún: una excepción de socket cerrado al notificar a un cliente Swing desconectado en la LAN podría abortar la actualización de estado en `SqliteTicketRepository`.

Para erradicar estos *Code Smells*, el diseño aplica tres patrones GoF complementarios: **Factory Method**, **Chain of Responsibility** y **Observer**.

---

## 2. Catálogo Formal de Patrones de Diseño (GoF)

### 2.1 Patrón Creacional: Factory Method

#### 2.1.1 Propósito en el Service Desk
Encapsular la instanciación polimórfica de las subclases concretas de `Ticket` (`HardwareTicket`, `SoftwareTicket`, `NetworkTicket`, `AccessTicket`) según `TicketCategory`, resolviendo de manera uniforme la prioridad ITIL (`PriorityLevel`), el código correlativo, la fecha límite contractual (`dueAt`) y el protocolo operativo de soporte.

#### 2.1.2 Participantes y Correspondencia 1:1 con el Código Java 25
- **`Creator` (`TicketFactory`):** Clase abstracta en `pe.edu.unmsm.fisi.servicedesk.domain.factory` que define el método plantilla `createTicket(CreateTicketData data, long seqNumber, Instant now): Ticket`, el método de cruce ITIL `resolvePriority(ImpactLevel, UrgencyLevel)` y el método fábrica abstracto `#buildTicket(...)`.
- **`ConcreteCreator`:** `HardwareTicketFactory`, `SoftwareTicketFactory`, `NetworkTicketFactory`, `AccessTicketFactory`.
- **`Product` (`Ticket`):** Entidad raíz abstracta en `pe.edu.unmsm.fisi.servicedesk.domain.entities` que declara `calculateDefaultSlaHours()` y `getSupportProtocol()`.
- **`ConcreteProduct`:** `HardwareTicket`, `SoftwareTicket`, `NetworkTicket`, `AccessTicket`.

#### 2.1.3 Diagrama UML 2.5.1 del Patrón en el Dominio

```plantuml
@startuml factory_method_servicedesk
skinparam classAttributeIconSize 0
skinparam roundcorner 6
skinparam defaultFontName Arial
skinparam defaultFontSize 10

package "pe.edu.unmsm.fisi.servicedesk.domain.factory" {
  class CreateTicketData <<record>> {
    + title: String
    + description: String
    + category: TicketCategory
    + impact: ImpactLevel
    + urgency: UrgencyLevel
    + requesterId: String
    + simulationSlaSeconds: Long
  }

  abstract class TicketFactory {
    + createTicket(data: CreateTicketData, seqNumber: long, now: Instant): Ticket
    + resolvePriority(impact: ImpactLevel, urgency: UrgencyLevel): PriorityLevel
    # {abstract} buildTicket(id: String, code: String, data: CreateTicketData, priority: PriorityLevel, createdAt: Instant, dueAt: Instant): Ticket
  }

  class HardwareTicketFactory extends TicketFactory {
    # buildTicket(...): Ticket
  }
  class SoftwareTicketFactory extends TicketFactory {
    # buildTicket(...): Ticket
  }
  class NetworkTicketFactory extends TicketFactory {
    # buildTicket(...): Ticket
  }
  class AccessTicketFactory extends TicketFactory {
    # buildTicket(...): Ticket
  }
}

package "pe.edu.unmsm.fisi.servicedesk.domain.entities" {
  abstract class Ticket {
    + {abstract} calculateDefaultSlaHours(): double
    + {abstract} getSupportProtocol(): String
  }
  class HardwareTicket extends Ticket
  class SoftwareTicket extends Ticket
  class NetworkTicket extends Ticket
  class AccessTicket extends Ticket
}

TicketFactory ..> CreateTicketData : usa >
TicketFactory ..> Ticket : crea >
HardwareTicketFactory ..> HardwareTicket : <<creates>>
SoftwareTicketFactory ..> SoftwareTicket : <<creates>>
NetworkTicketFactory ..> NetworkTicket : <<creates>>
AccessTicketFactory ..> AccessTicket : <<creates>>
@enduml
```

---

### 2.2 Patrón de Comportamiento: Chain of Responsibility

#### 2.2.1 Propósito en el Service Desk
Desacoplar a `TicketService` de las reglas de transición jerárquica entre niveles de soporte (`LEVEL_1 -> LEVEL_2 -> LEVEL_3`). Cada eslabón decide si posee competencia para procesar el escalamiento del ticket según su `SupportLevel` actual o si debe delegarlo al siguiente eslabón configurado en la cadena.

#### 2.2.2 Participantes y Correspondencia 1:1 con el Código Java 25
- **`Handler` (`SupportLevelHandler`):** Clase abstracta en `pe.edu.unmsm.fisi.servicedesk.domain.chain` con referencia `#nextHandler`, método encadenador `+setNext(SupportLevelHandler)` y método plantilla final `+handle(Ticket ticket, String reason, Instant now): EscalationResult`.
- **`ConcreteHandler`:**
  - `L1SupportHandler`: Atiende tickets en `SupportLevel.LEVEL_1` y los transiciona a `LEVEL_2` (o directo a `LEVEL_3` en incidentes `P1_CRITICAL` con política de salto si aplica), actualizando el estado a `TicketStatus.ESCALATED` y registrando un `EscalationRecord`.
  - `L2SupportHandler`: Atiende tickets en `SupportLevel.LEVEL_2` y los transiciona a `LEVEL_3` con su respectivo OLA de siguiente nivel.
  - `L3SupportHandler`: Eslabón terminal para `SupportLevel.LEVEL_3`; documenta que el incidente ya se encuentra en el máximo escalafón especializado de la OGTI sin generar nulidad ni excepciones no controladas.
- **`Client` (`TicketService`):** Mantiene una única referencia a la cabeza de la cadena (`SupportLevelHandler escalationChain`).

#### 2.2.3 Diagrama UML 2.5.1 del Patrón en el Dominio

```plantuml
@startuml chain_responsibility_servicedesk
skinparam classAttributeIconSize 0
skinparam roundcorner 6
skinparam defaultFontName Arial
skinparam defaultFontSize 10

package "pe.edu.unmsm.fisi.servicedesk.domain.chain" {
  class EscalationResult <<record>> {
    + ticketId: String
    + ticketCode: String
    + escalated: boolean
    + previousLevel: SupportLevel
    + newLevel: SupportLevel
    + status: TicketStatus
    + message: String
    + timestamp: Instant
  }

  abstract class SupportLevelHandler {
    # nextHandler: SupportLevelHandler
    + setNext(handler: SupportLevelHandler): SupportLevelHandler
    + handle(ticket: Ticket, reason: String, now: Instant): EscalationResult
    # {abstract} canHandle(ticket: Ticket): boolean
    # {abstract} processEscalation(ticket: Ticket, reason: String, now: Instant): EscalationResult
  }

  class L1SupportHandler extends SupportLevelHandler {
    # canHandle(ticket: Ticket): boolean
    # processEscalation(ticket: Ticket, reason: String, now: Instant): EscalationResult
  }

  class L2SupportHandler extends SupportLevelHandler {
    # canHandle(ticket: Ticket): boolean
    # processEscalation(ticket: Ticket, reason: String, now: Instant): EscalationResult
  }

  class L3SupportHandler extends SupportLevelHandler {
    # canHandle(ticket: Ticket): boolean
    # processEscalation(ticket: Ticket, reason: String, now: Instant): EscalationResult
  }
}

SupportLevelHandler o--> "0..1" SupportLevelHandler : nextHandler
SupportLevelHandler ..> EscalationResult : retorna >
@enduml
```

---

### 2.3 Patrón de Comportamiento: Observer

#### 2.3.1 Propósito en el Service Desk
Establecer un mecanismo de suscripción uno-a-muchos que permita a `TicketService` emitir alertas tempranas (`NEAR_BREACH`) y de vencimiento (`BREACHED`) mediante eventos inmutables `SlaBreachEvent`, sin conocer si el canal destino escribe en consola (`ConsoleLogObserver`) o difunde tramas NDJSON `SLA_ALERT` sobre Sockets TCP hacia los tableros Swing (`TcpBroadcastObserver`).

#### 2.3.2 Participantes y Correspondencia 1:1 con el Código Java 25
- **`Subject` (`ISlaSubject`):** Interfaz en `pe.edu.unmsm.fisi.servicedesk.domain.observer` con `attach(ISlaObserver)`, `detach(ISlaObserver)` y `notifyObservers(SlaBreachEvent)`.
- **`ConcreteSubject` (`SlaBreachNotifier`):** Implementa `ISlaSubject` utilizando una colección segura frente a concurrencia (`CopyOnWriteArrayList<ISlaObserver>`) y aísla excepciones individuales por observador.
- **`Observer` (`ISlaObserver`):** Interfaz funcional con `+onSlaBreached(SlaBreachEvent event): void`.
- **`ConcreteObserver`:** `ConsoleLogObserver` (auditoría local) y `TcpBroadcastObserver` (invoca `ServiceDeskTcpServer.broadcastEvent("SLA_ALERT", event)` hacia las estaciones Swing LAN).

#### 2.3.3 Diagrama UML 2.5.1 del Patrón en el Dominio e Infraestructura

```plantuml
@startuml observer_servicedesk
skinparam classAttributeIconSize 0
skinparam roundcorner 6
skinparam defaultFontName Arial
skinparam defaultFontSize 10

package "pe.edu.unmsm.fisi.servicedesk.domain.observer" {
  enum SlaAlertType {
    NEAR_BREACH
    BREACHED
  }

  class SlaBreachEvent <<record>> {
    + eventId: String
    + ticketId: String
    + ticketCode: String
    + title: String
    + category: TicketCategory
    + priority: PriorityLevel
    + currentLevel: SupportLevel
    + alertType: SlaAlertType
    + dueAt: Instant
    + detectedAt: Instant
    + reason: String
  }

  interface ISlaSubject {
    + attach(observer: ISlaObserver): void
    + detach(observer: ISlaObserver): void
    + notifyObservers(event: SlaBreachEvent): void
  }

  interface ISlaObserver {
    + onSlaBreached(event: SlaBreachEvent): void
  }

  class SlaBreachNotifier implements ISlaSubject {
    - observers: List<ISlaObserver>
    + attach(observer: ISlaObserver): void
    + detach(observer: ISlaObserver): void
    + notifyObservers(event: SlaBreachEvent): void
  }
}

package "pe.edu.unmsm.fisi.servicedesk.infrastructure.observers" {
  class ConsoleLogObserver implements ISlaObserver {
    + onSlaBreached(event: SlaBreachEvent): void
  }

  class TcpBroadcastObserver implements ISlaObserver {
    - tcpServer: ServiceDeskTcpServer
    + onSlaBreached(event: SlaBreachEvent): void
  }
}

SlaBreachNotifier o-- "0..*" ISlaObserver : suscriptores
ISlaObserver ..> SlaBreachEvent : consume >
SlaBreachEvent --> SlaAlertType
@enduml
```

---

## 3. Justificación Rigurosa GRASP y SOLID (Clase por Clase)

La adopción de los tres patrones GoF supera objetivamente a una implementación procedimental porque garantiza estabilidad ante cambios frecuentes en reglas ITIL, canales de red TCP y tipos de incidencia.

| Clase / Interfaz | Patrón GoF | Principio GRASP Aplicado | Principio SOLID Cumplido | Justificación Técnica frente a Alternativa *Naive* |
| :--- | :---: | :--- | :--- | :--- |
| **`TicketFactory` y subclases concretas** | Factory Method | **Creador (Creator)** y **Polimorfismo** | **OCP** (Abierto/Cerrado) y **SRP** | La alternativa *naive* usa un `switch` en `TicketService` para calcular horas SLA e instanciar tipos. Con `TicketFactory`, agregar una categoría nueva solo exige crear una subclase de `Ticket` y su `TicketFactory` sin tocar `TicketService`. |
| **`Ticket`, `HardwareTicket`, `SoftwareTicket`, `NetworkTicket`, `AccessTicket`** | Factory Method (Product) | **Experto en Información (Information Expert)** | **LSP** (Sustitución de Liskov) y **SRP** | Cada entidad calcula si su SLA/OLA venció (`isSlaBreached`, `isNearSlaBreach`) y provee su protocolo (`getSupportProtocol`). Todas son 100% sustituibles como `Ticket` sin romper invariantes. |
| **`SupportLevelHandler`** | Chain of Responsibility | **Indirección** y **Bajo Acoplamiento** | **OCP** y **DIP** | Evita que `TicketService` conozca los detalles de transición entre N1, N2 y N3. La cadena puede reconfigurarse dinámicamente mediante `setNext(...)`. |
| **`L1SupportHandler`, `L2SupportHandler`, `L3SupportHandler`** | Chain of Responsibility | **Alta Cohesión** | **SRP** (Responsabilidad Única) | Cada manejador encapsula exclusivamente la regla de competencia (`canHandle`) y transición (`processEscalation`) de su nivel operativo. |
| **`ISlaSubject` / `ISlaObserver`** | Observer | **Variaciones Protegidas** y **Bajo Acoplamiento** | **ISP** (Segregación de Interfaces) y **DIP** | Interfaces mínimas y cohesivas ubicadas en `domain.observer`. El dominio depende únicamente de abstracciones, jamás de `java.net.Socket` ni de consola. |
| **`SlaBreachNotifier`** | Observer (ConcreteSubject) | **Alta Cohesión** | **SRP** y **DIP** | Administra el registro de observadores y el aislamiento de fallos en la difusión, descargando a `TicketService` de la gestión de suscriptores. |
| **`ConsoleLogObserver` / `TcpBroadcastObserver`** | Observer (ConcreteObserver) | **Bajo Acoplamiento** | **SRP** y **OCP** | Permiten añadir canales (ej. archivo de auditoría o nuevo canal TCP/desktop) implementando `ISlaObserver` sin alterar `SlaSchedulerWorker` ni `TicketService`. |
| **`TicketService`** | Coordinador (Application) | **Controlador** | **DIP** | Recibe por constructor `ITicketRepository`, `ISlaSubject` y `SupportLevelHandler`, permitiendo inyectar `SqliteTicketRepository` en producción o `InMemoryTicketRepository` en pruebas unitarias JUnit 5. |

---

## 4. Evidencia de Refactoring: Antes vs. Después (Java 25)

### 4.1 Caso 1: Eliminación del `switch` Gigante de Creación (*Factory Method*)

#### Antes (Diseño *Naive* con *Code Smell*: `Switch Statement` y violación de OCP/SRP)
```java
// ANTES: TicketService acoplado a todas las variantes de categoría y cálculo SLA
public Ticket createTicketNaive(CreateTicketDTO dto, Instant now) {
    PriorityLevel priority = resolvePriority(dto.impact(), dto.urgency());
    double slaHours;
    String protocol;

    switch (dto.category().toUpperCase()) {
        case "HARDWARE":
            slaHours = priority.getResolutionHours() * 1.25;
            protocol = "Diagnostico fisico en sitio y revision de garantia";
            break;
        case "SOFTWARE":
            slaHours = priority.getResolutionHours();
            protocol = "Revision de logs de aplicacion y parcheo remoto";
            break;
        case "NETWORK":
            slaHours = Math.max(1.0, priority.getResolutionHours() * 0.75);
            protocol = "Verificacion de enlace LAN, VLAN y enrutamiento";
            break;
        case "ACCESS":
            slaHours = Math.max(1.0, priority.getResolutionHours() * 0.5);
            protocol = "Validacion de identidad y restablecimiento de credenciales";
            break;
        default:
            throw new IllegalArgumentException("Categoria no soportada");
    }
    Instant dueAt = now.plusSeconds(Math.round(slaHours * 3600));
    return new GenericTicket(UUID.randomUUID().toString(), dto.title(), priority, dueAt, protocol);
}
```
**Code Smells identificados:** Método largo, acoplamiento directo a cada variante de negocio, duplicación de lógica de cálculo temporal y necesidad de editar `TicketService` ante cada nueva categoría.

#### Después (Diseño Refactorizado con *Factory Method* en Java 25)
```java
// DESPUÉS: TicketFactory encapsula el flujo común y delega la instanciación polimórfica
public abstract class TicketFactory {

    public final Ticket createTicket(CreateTicketData data, long seqNumber, Instant now) {
        PriorityLevel priority = resolvePriority(data.impact(), data.urgency());
        String id = UUID.randomUUID().toString();
        String code = String.format("INC-%04d", seqNumber);

        // Se instancia primero para consultar polimórficamente el SLA por defecto si no hay simulación
        Ticket prototype = buildTicket(id, code, data, priority, now, now);
        Duration slaDuration = (data.simulationSlaSeconds() != null && data.simulationSlaSeconds() > 0)
                ? Duration.ofSeconds(data.simulationSlaSeconds())
                : Duration.ofSeconds(Math.round(prototype.calculateDefaultSlaHours() * 3600));

        return buildTicket(id, code, data, priority, now, now.plus(slaDuration));
    }

    protected abstract Ticket buildTicket(
            String id, String code, CreateTicketData data,
            PriorityLevel priority, Instant createdAt, Instant dueAt);
}

// En TicketService: selección por mapa polimórfico sin condicionales rígidos
TicketFactory factory = factories.get(category);
Ticket ticket = factory.createTicket(data, seqNumber, now);
```
**Mejora verificada:** Eliminación total del `switch` en `TicketService`, cumplimiento estricto de OCP y cálculo polimórfico testeable por separado.

---

### 4.2 Caso 2: Desacoplamiento de Escalamiento y Notificación (*Chain of Responsibility + Observer*)

#### Antes (Diseño *Naive* con *Code Smell*: Condicionales Anidados y Notificación Acoplada a Red)
```java
// ANTES: Escalamiento rígido mezclado con impresión en consola y envío directo por Socket TCP
public void checkAndEscalateNaive(Ticket ticket, Instant now, ServiceDeskTcpServer tcpServer) {
    if (ticket.isSlaBreached(now)) {
        // Code smell 1: Notificación rígida acoplada a infraestructura dentro del servicio
        System.out.println("[ALERTA] SLA vencido: " + ticket.getCode());
        tcpServer.broadcastRaw("{\"type\":\"EVENT\",\"action\":\"SLA_ALERT\",\"code\":\"" + ticket.getCode() + "\"}");

        // Code smell 2: Cadena condicional rígida difícil de extender
        if (ticket.getCurrentLevel() == SupportLevel.LEVEL_1) {
            ticket.escalate(SupportLevel.LEVEL_2, "SLA_BREACH_TIMEOUT", now, Duration.ofHours(2));
        } else if (ticket.getCurrentLevel() == SupportLevel.LEVEL_2) {
            ticket.escalate(SupportLevel.LEVEL_3, "SLA_BREACH_TIMEOUT", now, Duration.ofHours(4));
        } else {
            throw new IllegalStateException("Ya esta en nivel 3");
        }
        repository.update(ticket);
    }
}
```
**Code Smells identificados:** Acoplamiento directo de la lógica de dominio con `ServiceDeskTcpServer` (violación de DIP), mezcla de responsabilidades (SRP), riesgo de abortar la persistencia si falla un socket y fragilidad ante nuevos niveles de soporte.

#### Después (Diseño Refactorizado con *Observer* + *Chain of Responsibility* en Java 25)
```java
// DESPUÉS: TicketService orquesta abstracciones limpias del dominio (DIP + SRP + OCP)
public EscalationResult verifyAndEscalateTicket(String ticketId, Instant now) {
    Ticket ticket = getTicket(ticketId);
    if (!ticket.isActive() || !ticket.isSlaBreached(now)) {
        return new EscalationResult(
                ticket.getId(), ticket.getCode(), false,
                ticket.getCurrentLevel(), ticket.getCurrentLevel(),
                ticket.getStatus(), "SLA vigente o ticket inactivo", now);
    }

    SlaBreachEvent event = new SlaBreachEvent(
            UUID.randomUUID().toString(), ticket.getId(), ticket.getCode(),
            ticket.getTitle(), ticket.getCategory(), ticket.getPriority(),
            ticket.getCurrentLevel(), SlaAlertType.BREACHED,
            ticket.getDueAt(), now, "SLA_BREACH_TIMEOUT");
    slaNotifier.notifyObservers(event); // Observer: ConsoleLogObserver + TcpBroadcastObserver

    EscalationResult result = escalationChain.handle(ticket, "SLA_BREACH_TIMEOUT", now); // Chain
    ticketRepository.update(ticket); // Persistencia SQLite garantizada ante fallos de red
    return result;
}
```
**Mejora verificada:**
- `SlaBreachNotifier.notifyObservers(event)` desacopla completamente al dominio de `ServiceDeskTcpServer`; si un cliente Swing cierra su socket abruptamente, `TcpBroadcastObserver` aísla la excepción y el escalamiento se persiste con éxito en `servicedesk.db`.
- `SupportLevelHandler.handle(...)` encapsula el flujo `L1SupportHandler -> L2SupportHandler -> L3SupportHandler`, permitiendo pruebas unitarias independientes de cada eslabón con cobertura de ramas $\ge 90\%$ en JaCoCo.
