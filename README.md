# 🖥️ Sistema de Mesa de Ayuda de TI (Service Desk — OGTI)

Sistema de gestión de incidencias de TI desarrollado como proyecto integrador de la asignatura **Diseño de Sistemas de Información**, de la Facultad de Ingeniería de Sistemas e Informática de la **Universidad Nacional Mayor de San Marcos (UNMSM)**, durante el semestre académico 2026-2.

El proyecto corresponde al **Caso B: Sistema de Mesa de Ayuda de TI en una entidad pública** y sigue el marco metodológico **Agile Unified Process (AUP)**.

Se implementa un prototipo vertical (*Vertical Slice*) de extremo a extremo del caso de uso crítico:

> Registrar una incidencia y escalarla automáticamente cuando se incumpla el SLA.

La solución utiliza una arquitectura **Cliente-Servidor mediante Sockets TCP y NDJSON**, una interfaz de escritorio basada en **Java Swing con MVC** y persistencia en **SQLite (WAL)**. No utiliza arquitectura web ni comunicación HTTP.

---

## ✨ Funcionalidades principales

### 1. Gestión de incidencias

- Registro de incidencias según categoría: `HARDWARE`, `SOFTWARE`, `NETWORK` y `ACCESS`.
- Clasificación automática de prioridad basada en impacto y urgencia, siguiendo criterios de ITIL v4.
- Cálculo automático de fechas límite (`dueAt`) según el SLA.
- Seguimiento del ciclo de vida de las incidencias.
- Confirmación y reapertura de soluciones por parte del solicitante.

### 2. Escalamiento automático de SLA

Implementación de mecanismos de diseño orientados a objetos mediante patrones GoF:

| Patrón | Implementación | Responsabilidad |
|---|---|---|
| Factory Method | `TicketFactory` | Creación de tickets y asignación de prioridad y SLA. |
| Chain of Responsibility | `SupportLevelHandler` | Escalamiento progresivo entre N1, N2 y N3. |
| Observer | `SlaBreachNotifier` | Notificación de proximidad y vencimiento del SLA. |

El flujo de escalamiento contempla:

- Escalamiento jerárquico: `LEVEL_1 → LEVEL_2 → LEVEL_3`.
- Derivación directa a N3 para incidencias `P1_CRITICAL`.
- Control de tiempos operativos por nivel mediante `olaDueAt`.
- Eventos de proximidad al vencimiento (`NEAR_BREACH`) y de incumplimiento (`BREACHED`).

### 3. Sistema de notificaciones

Arquitectura desacoplada basada en Observer, con diferentes canales de notificación:

- `ConsoleLogObserver`: registro de eventos en consola.
- `EmailAlertObserver`: canal de alertas por correo electrónico.
- `TcpBroadcastObserver`: difusión de alertas SLA en tiempo real hacia los clientes conectados.

### 4. Interfaces diferenciadas por rol

La aplicación cuenta con espacios de trabajo específicos para cada tipo de usuario:

- **Solicitante (`REQUESTER`):** registro asistido de incidencias, vista previa de clasificación ITIL, seguimiento visual en cuatro pasos y confirmación o reapertura de soluciones.
- **Soporte N1 / N2 / N3:** consola de atención con indicadores de cola, tarjetas de incidencias, alertas de escalamiento, seguimiento del SLA y checklist operativo.
- **Supervisor OGTI (`GLOBAL_VIEW`):** panel de control global con indicadores consolidados, filtros por nivel y estado, y visualización de eventos TCP en tiempo real.

---

## 🛠️ Stack tecnológico

| Componente | Tecnología |
|---|---|
| Lenguaje / Runtime | Java 25.0.1 |
| Gestión de dependencias | Apache Maven 3.9.12 |
| Interfaz gráfica | Java Swing |
| Diseño visual | FlatLaf 3.8 |
| Comunicación | TCP Sockets + NDJSON |
| Serialización JSON | Gson 2.11.0 |
| Base de datos | SQLite |
| Persistencia | SQLite JDBC 3.54.1.0 + WAL |
| Pruebas unitarias | JUnit Jupiter 5.11.4 |
| Cobertura | JaCoCo 0.8.16 |

---

## 📋 Requisitos previos

Antes de ejecutar el proyecto, asegúrate de contar con:

- **JDK 25** (Oracle JDK u OpenJDK).
- **Apache Maven 3.9 o superior**.
- Sistema operativo Windows para utilizar los scripts `.bat` incluidos.

---

## 🚀 Instalación y compilación

Clona el repositorio:

```bash
git clone https://github.com/MBreadd/DSI_PROYECTO_G5_REPO.git
cd DSI_PROYECTO_G5_REPO
```

Ejecuta la compilación, las pruebas automatizadas y el empaquetado:

```bash
mvn clean verify
```

Este proceso compila el proyecto, ejecuta las pruebas JUnit, genera el reporte de cobertura y empaqueta el JAR ejecutable.

**Artefactos generados:**

| Archivo | Descripción |
|---|---|
| `target/servicedesk-1.0.0.jar` | Aplicación ejecutable. |
| `target/site/jacoco/index.html` | Reporte de cobertura de código. |

---

## ▶️ Ejecución

### 1. Modo Demo (una sola PC)

Permite simular todo el sistema en una única computadora, iniciando un servidor TCP local y una base de datos independiente.

```powershell
.\run-demo.bat
```

También puedes ejecutarlo directamente:

```bash
java -jar target/servicedesk-1.0.0.jar --demo
```

**Características del modo Demo:**

- Servidor TCP embebido en `127.0.0.1:5050`.
- Base de datos `servicedesk-demo.db`.
- Selector de roles para simular los diferentes perfiles.
- Configuración de SLA acelerado: 10, 20, 30 y 60 segundos.

### 2. Modo Multi-PC (red LAN)

Permite conectar diferentes computadoras a un servidor central mediante TCP.

**Paso 1. Iniciar el servidor central**

En la computadora que actuará como servidor OGTI:

```powershell
.\run-server.bat
```

El servidor mostrará las direcciones IPv4 disponibles, el puerto TCP, los clientes conectados y los eventos SLA.

Para ejecutarlo sin interfaz gráfica:

```bash
java -jar target/servicedesk-1.0.0.jar --server --nogui
```

**Paso 2. Conectar los clientes**

En cada computadora cliente:

```powershell
.\run-client.bat
```

Selecciona la pestaña **Cliente LAN (Equipo TI)** e introduce:

- Dirección IP del servidor central.
- Puerto TCP: `5050`.
- Rol correspondiente: Solicitante, N1, N2 o N3.

**Paso 3. Consultar opciones disponibles**

```bash
java -jar target/servicedesk-1.0.0.jar --help
```

---

## 🧪 Pruebas y calidad de software

El proyecto incorpora pruebas automatizadas para validar el comportamiento del sistema en distintos niveles:

| Tipo de prueba | Enfoque | Cantidad |
|---|---|---:|
| Caja Negra | Particiones de equivalencia y análisis de valores límite (BVA). | 40 |
| Caja Blanca | Cobertura de ramas en patrones GoF y estados. | 38 |
| Integración | Comunicación TCP multi-cliente y persistencia SQLite WAL. | 1 |
| **Total** | | **79** |

Para ejecutar las pruebas y generar el reporte de cobertura:

```bash
mvn clean verify
```

El reporte HTML estará disponible en:

```text
target/site/jacoco/index.html
```

---

## 📁 Estructura del proyecto

```text
DSI_PROYECTO_G5_REPO/
│
├── AGENTS.md
├── README.md
├── pom.xml
│
├── run-demo.bat
├── run-server.bat
├── run-client.bat
│
├── docs/
│   └── diagrams/
│       └── Diagramas StarUML
│
└── src/
    ├── main/
    │   └── java/pe/edu/unmsm/fisi/servicedesk/
    │       ├── domain/
    │       ├── application/
    │       ├── infrastructure/
    │       └── presentation/
    │
    └── test/
        └── java/pe/edu/unmsm/fisi/servicedesk/
            ├── blackbox/
            ├── whitebox/
            └── integration/
```

**Responsabilidad de los paquetes:**

- `domain/`: entidades del dominio, reglas de negocio y patrones GoF.
- `application/`: servicios de aplicación y objetos de transferencia de datos (DTO).
- `infrastructure/`: persistencia SQLite, comunicación TCP, NDJSON y observadores.
- `presentation/`: interfaz gráfica Java Swing, arquitectura MVC y vistas por rol.
- `test/`: pruebas de caja negra, caja blanca e integración.

---

## 👥 Integrantes del equipo

| N.º | Integrante | Código de estudiante |
|---:|---|---|
| 1 | Luis Mario Saldaña Sánchez | 24200038 |
| 2 | Sebastian Emanuel Quezada Pairazaman | 24200030 |
| 3 | Granda Salazar Rodrigo Christopher | 24200017 |
| 4 | Tamara Lloclla, Roger Marcelo | 23200220 |
| 5 | Juan Pablo Quispe Arango | 24200121 |
| 6 | Milagros Sofia Treviño Alvarado | 24200219 |

---

## 🎓 Contexto académico

**Universidad Nacional Mayor de San Marcos (UNMSM)**  
Facultad de Ingeniería de Sistemas e Informática (FISI)  
Escuela Profesional de Ingeniería de Sistemas.

- **Asignatura:** Diseño de Sistemas de Información.
- **Semestre:** 2026-2.
- **Proyecto:** Caso B — Sistema de Mesa de Ayuda de TI.
- **Metodología:** Agile Unified Process (AUP).

---

*Proyecto académico desarrollado con fines educativos.*