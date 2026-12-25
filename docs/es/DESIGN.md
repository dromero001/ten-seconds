# Ten Seconds: diseño

[In English](../DESIGN.md)

Transferencias inmediatas SEPA entre dos bancos simulados: se comprueba el nombre de quien cobra antes de que el cliente autorice,
unas reglas que se pueden explicar buscan el fraude y el dinero llega, o vuelve, en diez segundos. Cuando se pierde un mensaje,
nadie pierde un céntimo.

Estado: aprobado por el autor (24/12/2026). Las tres fases están hechas, salvo el ayudante de IA, que es
opcional.

## Por qué este proyecto

Desde el 9 de octubre de 2025, los bancos de la zona del euro tienen que comprobar el nombre de quien cobra antes de una
transferencia (Reglamento (UE) 2024/886). La mitad fácil de un pago inmediato es aquella en la que todo funciona. Este proyecto
trata de la otra mitad: un banco que contesta tarde, o nunca, mientras un cliente mira la pantalla.

Completa a [SEPA Ledger](https://github.com/dromero001/sepa-ledger), una aplicación de escritorio en Kotlin para remesas y ficheros
de pagos. Este es un conjunto de servicios en Java con una web.

## Decisiones del autor (24/12/2026)

- Un solo repositorio: pagos inmediatos, antifraude y una web accesible.
- La web habla castellano, euskera, inglés y francés.
- Java, Spring Boot, PostgreSQL, Kafka, Docker y Angular.
- Ni nombre, ni logotipo, ni colores de un banco real.
- Toda la documentación, en español y en inglés.

## Las normas que cumplimos

Leídas en los documentos originales, no en resúmenes, que se contradicen entre sí:

| Norma | Valor | Fuente |
|---|---|---|
| Verificación del beneficiario: tiempo máximo de respuesta | 5 s, mejor 1 s o menos | EPC218-23 v1.0, 3.3.2 |
| Resultados de la verificación | `MTCH`, `CMTC` (con el nombre registrado), `NMTC`, `NOAP` | EPC103-24 v1.1.1, 4.2.5 |
| Cómo comparar nombres | limpieza, coincide, coincide en parte, no coincide | EPC288-23 v1.0 |
| Cuándo empieza a contar el reloj | cuando el banco recibe la orden autorizada (*Time Stamp*) | EPC004-16 2025 v1.1, 4.2.1 |
| Tiempo objetivo | 5 s | el mismo, 4.2.3 B |
| Límite: el banco de quien cobra tiene que haber contestado a la cámara | 7 s | el mismo, 4.2.3 C |
| La confirmación tiene que llegar al banco de quien paga | 9 s | el mismo, 4.2.3 C |
| Sin respuesta: se libera el dinero de quien paga y se le avisa | 10 s | el mismo, 4.2.3 D |

Dos consecuencias dan forma a todo el diseño:

1. **El banco de quien paga no puede decidir por su cuenta que un pago ha fallado** (4.2.3 C). A los 10 s devuelve el dinero al
   cliente, pero el pago queda *sin confirmar*, no *rechazado*, y la garantía en la cámara sigue reservada.
2. **Un sí puede llegar después de esos 10 s** (1.4, paso 8). Quien cobra tiene el dinero y quien paga lo ha recuperado. El
   reglamento deja en manos del banco lo que pasa después, así que es una decisión nuestra: la [decisión 3](adr/0003-late-confirmation.md).

## Las piezas

```
      web ──► Banco A ──► cámara de compensación ──► Banco B
                │  ◄── comprobar el nombre, directo ──►  │
                ├── PostgreSQL A    PostgreSQL C          ├── PostgreSQL B
                └── antifraude A                          └── antifraude B   (alimentados por Kafka, cada uno con su PostgreSQL)
```

- **Banco**: una aplicación Spring Boot que se arranca dos veces con distinta configuración, cada una con su base de datos. Las dos
  pueden pagar y cobrar. No comparten tablas ni memoria: solo se mandan mensajes.
- **Cámara de compensación**: reserva la garantía de cada banco, pasa los mensajes, aplica el límite de 7 s y se la puede
  estropear a propósito: retrasar, perder o duplicar mensajes. Representa a una cámara real; no lo es.
- **Web**: una aplicación Angular que sirve cada banco, para sus clientes y para su personal, que tiene los mandos para estropear la
  red.

## Fase 1: pagos

1. **Cuentas y contabilidad.** Partida doble, solo se añade, y los saldos salen de los apuntes. Una reserva es un apunte a la
   cuenta «pagos en curso», así que el saldo disponible siempre es correcto.
2. **Verificación del beneficiario.** El banco A pregunta al B antes de que el cliente autorice. Si coincide en parte, se enseña el
   nombre registrado; si no coincide, se avisa con palabras sencillas y decide el cliente; si no hay respuesta en 5 s, se dice «no
   se ha podido comprobar», nunca que coincide. Cada cuenta puede hacer 30 consultas por hora, y el banco preguntado contesta sobre
   cada una de sus cuentas como mucho cien veces por hora, para que no sirvan para averiguar de quién es una cuenta, ni desde la
   página ni hablando con un banco directamente. La comprobación es obligación del banco, no elección del cliente: una orden cuyo nombre el cliente no
   comprobó, o comprobó y luego cambió, la comprueba el banco antes de juzgarla.
3. **Pago.** Autorizar → reservar → enviar → confirmar. Una clave por orden: pulsar dos veces paga una.

```
SENT ──► COMPLETED
  ├────► REJECTED         (se devuelve el dinero)
  └────► UNCONFIRMED      (10 s, se devuelve el dinero)
             ├────► REJECTED
             └────► COMPLETED_LATE  (decisión 3)
```

   Reservar y enviar son una sola transacción, así que un pago nace en `SENT`. Una orden que no se admite (sin saldo, banco
   desconocido) no deja rastro: el cliente la corrige y prueba otra vez.

4. **Aguanta una caída.** Los mensajes salen de una bandeja que se escribe en la misma transacción que la contabilidad. Lo que hace
   un mensaje al llegar depende del estado de su pago, así que uno repetido no cambia nada; dos respuestas que se contradicen
   dejan el pago como estaba y quedan como incidencia para una persona, en vez de elegir una. Los plazos están en la base de
   datos: tras un reinicio, el pago que ya pasó de 10 s se cierra enseguida.
5. **Mensajes ISO 20022** entre los bancos y la cámara (`pacs.008.001.08`, `pacs.002.001.10`, `pacs.028.001.03`), validados con los
   esquemas oficiales al escribirlos y al leerlos.

**Está terminada cuando** una prueba pasa miles de pagos mientras se retrasan, pierden, duplican y desordenan mensajes y un banco
se reinicia a la mitad, y al final las cuentas de los dos bancos y de la cámara coinciden al céntimo, sin ningún pago aplicado
dos veces.

## Fase 2: antifraude explicable

Cómo ha quedado: [el antifraude](FRAUD.md) y la [decisión 6](adr/0006-fraud-check-apart-fed-by-events.md).

- Actúa entre la autorización y la reserva, con un máximo de 300 ms dentro de los diez segundos.
- **Reglas con nombre, no una caja negra**: destinatario nuevo con importe alto, nombre que no coincidía, muchos pagos en pocos
  minutos, casi todo el saldo saliendo de golpe, cuenta que recibe y se vacía. Cada una da puntos y un motivo.
- Resultado: dejar pasar, avisar al cliente (con el porqué y qué comprobar) o parar. Los límites son configuración con versión;
  cada decisión guarda las reglas, su versión y los datos que vio, para poder explicarla y repetirla meses después.
- **Si la comprobación falla o tarda**, los pagos por debajo de un importe pasan y quedan marcados; el resto no se admite.
- Aquí entra Kafka: los pagos alimentan el historial de cada cliente y cuenta que leen las reglas.
- Se mide con datos inventados y etiquetados: cuánto fraude detecta y a cuántos clientes honrados molesta. Se publican las dos
  cifras, buenas o malas. Unos datos inventados no dicen nada del fraude real, y el LEEME lo dirá.
- Ayudante de IA opcional: reescribe el motivo guardado con las palabras y en el idioma del cliente. No decide nunca, no ve nombres
  ni IBAN y, sin él, hay un texto fijo para cada regla.

## Fase 3: web

Cómo ha quedado: [la accesibilidad](ACCESSIBILITY.md) y la [decisión 7](adr/0007-sign-in-and-one-time-codes.md).

- **Cliente**: entrar, cuentas, pagar (quién, comprobar el nombre, importe, confirmar), seguir los diez segundos en directo e
  historial.
- **Confirmar un pago** enseña importe y destinatario, y la confirmación solo vale para esos dos: si cambia uno, se confirma de
  nuevo. El código de un solo uso es simulado y sale en pantalla, bien etiquetado.
- **Operaciones**: pagos por estado, los que están sin confirmar o llegaron tarde, y los mandos de la cámara.
- **Accesible**: WCAG 2.2 AA. Letra grande sin que se rompa, todo con teclado y lector de pantalla, el estado nunca solo con
  color, palabras sencillas. Comprobaciones automáticas con axe en la CI y un repaso a mano; las automáticas no lo ven todo.
- **Cuatro idiomas**, que se cambian sin recargar, con fechas e importes en el formato de cada uno. Una prueba falla si falta un
  texto en alguno. **El euskera y el francés los revisa alguien que los hable antes de anunciarlos.**

Las fases 1 y 2 llevan la pantalla mínima para poder enseñarlas; la fase 3 las convierte en un producto.

## Tecnología

| | Elección | Por qué |
|---|---|---|
| Lenguaje | Java 25 (LTS) | Es lo que piden las ofertas de banca en España |
| Marco | Spring Boot 4.2 | Lo mismo |
| Base de datos | PostgreSQL, SQL directo | Aquí las restricciones y los bloqueos trabajan de verdad; sin un ORM que los esconda |
| Mensajes | HTTP y bandeja de salida (fase 1), Kafka (fase 2) | Kafka entra cuando hay algo que darle |
| Web | Angular 22 | Lo mismo que Java |
| Construcción | Gradle, un módulo por pieza | Igual que en los otros proyectos del autor |
| Pruebas | JUnit, PostgreSQL embebido, Playwright y axe | Todo, salvo el conjunto completo, funciona sin Docker |
| Operación | Docker Compose, GitHub Actions; salud y la cifra de los cinco segundos en la página de Operaciones | Una orden para probarlo; sin trazas, que un despliegue real añadiría |

## Límites conocidos

- La cámara envía los mensajes de uno en uno. Un banco que acepta la conexión y no contesta retrasa hasta 2 s cada mensaje, también
  los del otro banco. El dinero queda a salvo, pero habría pagos fuera de plazo.
- El límite de consultas de nombres, sus últimos resultados, las sesiones y los códigos de un solo uso se guardan en memoria: al
  reiniciar el banco, los clientes vuelven a entrar y un nombre ya comprobado cuenta como «no se ha podido comprobar».
- Los programas no se identifican entre sí, salvo para los mandos de la demostración y las preguntas al antifraude, que solo puede
  enviar un banco ([decisión 8](adr/0008-demo-controls-go-through-the-bank.md)); no hay HTTPS y la contraseña de la demostración es
  pública. Por eso solo escuchan en el propio ordenador. En concreto, un programa de ese mismo ordenador podría enviar a un banco un
  `pacs.002` como si fuera la cámara y completar o rechazar un pago, o enviar a la cámara una orden en nombre de un banco (la cámara
  sí comprueba que el remitente que dice el mensaje es el banco cuya cobertura gasta, [decisión 4](adr/0004-the-clearing-system-decides-once.md),
  pero no que el mensaje venga de verdad de él). La demostración solo vale si nada hostil corre en la misma máquina. Los
  participantes reales firman sus mensajes y hablan por conexiones autenticadas en los dos sentidos; este no.
- Todos los plazos se cuentan desde la marca de tiempo que pone el banco de quien paga, así que se da por hecho que los relojes de
  los tres programas están en hora (NTP). Una marca de tiempo más de dos segundos en el futuro la rechazan la cámara y el banco de
  quien cobra, porque daría al pago más tiempo del que tiene; un reloj atrasado solo hace que los pagos parezcan más viejos y
  caduquen antes.
- `:demo:run` arranca un PostgreSQL embebido que admite como superusuario cualquier conexión local y un Kafka sin autenticación.
  Cualquier programa del mismo ordenador puede leer y cambiar el dinero inventado, y PostgreSQL puede ejecutar órdenes con la
  identidad de quien lanzó la demostración. Inocuo si se lanza como un usuario normal; nunca con privilegios de administrador.

## Lo que no es

Ni un banco ni algo certificado: no hay conexión real con una cámara ni con otro banco, los clientes y el dinero son inventados, la
autenticación reforzada será simulada, no se comprueban listas de sanciones y no hay devoluciones ni reclamaciones. El LEEME lo
dice al principio.

## Riesgos

- **Tamaño.** Tres fases que se pueden enseñar por separado; parar tras la primera deja ya una historia completa.
- **Normas mal leídas.** Cada una cita su apartado en la prueba que la comprueba.
- **Que parezca un tutorial.** Lo que lo distingue es la prueba de averías y la confirmación tardía, así que van primero.
