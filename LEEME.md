# Ten Seconds

Transferencias inmediatas SEPA entre dos bancos simulados: se comprueba el nombre de quien cobra, unas reglas que se
pueden explicar buscan el fraude y el dinero llega o vuelve en diez segundos, aunque se pierdan mensajes. [In English](README.md)

**Estado: las tres fases están terminadas.** Pagos, comprobación del nombre, antifraude explicable y una web accesible en cuatro
idiomas. El euskera y el francés aún no los ha revisado nadie que los hable, y la web lo dice.

> Proyecto de portafolio. No es un banco, no está certificado ni conectado a ningún sistema de pagos real. Los clientes y el
> dinero son inventados.

## Por qué se llama «Ten Seconds»

Porque diez segundos son la promesa de una transferencia inmediata europea: desde que el banco recibe la orden, el dinero ha
llegado a quien cobra o vuelve a estar disponible para quien paga. Lo exige la ley en la zona del euro (Reglamento (UE) 2024/886)
y es el número que da forma a todo lo demás: qué pasa en el segundo cinco, en el siete, en el nueve y en el diez y, sobre todo, en
el doce.

## La pregunta que responde

Pasan diez segundos y nadie ha dicho si el pago llegó. Las normas mandan devolver el dinero al cliente. Dos segundos después
llega la respuesta: *sí llegó*. Ahora quien cobra tiene el dinero y quien paga también. ¿Quién lo pone?

[Nuestra respuesta](docs/es/adr/0003-late-confirmation.md) y [cómo se ponen de acuerdo tres sistemas que pierden mensajes](docs/es/adr/0004-the-clearing-system-decides-once.md).

## Pruébalo

Con Java 25 y nada más, ni siquiera una base de datos, Kafka o Node:

```
./gradlew :demo:run
```

Abre el banco A en http://localhost:8101 y el banco B en http://localhost:8102, en dos ventanas. En la
página de entrada hay personas de prueba para elegir. Envía un pago. Después entra como Operaciones, elige «La respuesta tarda doce
segundos» y envía otro. Para ver el antifraude, envía 2.100 € a alguien nuevo: con los 2.500 € con los que empiezan las personas de
prueba, eso es mucho dinero para un desconocido y casi todo el saldo de golpe, que es lo que hace falta para que avise.

Con Docker, y con datos que se conservan: `docker compose up --build`.

La contraseña la sabe todo el mundo y no hay HTTPS, así que los programas solo escuchan en tu propio ordenador. `:demo:run`
levanta además un PostgreSQL y un Kafka propios, sin contraseña, a los que llega cualquier programa de tu ordenador: lánzalo como
un usuario normal, nunca como administrador.

## Pruebas, no promesas

`./gradlew :failure-tests:test` pasa 5.000 órdenes por dos bancos y una cámara de compensación, ocho veces, mientras la red
pierde, repite, retrasa y desordena mensajes y los procesos se caen a mitad de una operación. Y una vez más, con 1.500 órdenes,
sobre bases de datos PostgreSQL reales y con los mensajes oficiales ISO 20022. Al final comprueba, al céntimo, que:

- las tres contabilidades coinciden en todos los pagos y ninguno se aplicó dos veces;
- los clientes tienen, entre todos, exactamente el dinero del principio más lo que los bancos han adelantado por ellos;
- nadie se quedó en descubierto ni esperando;
- los problemas fueron de verdad: hubo confirmaciones tardías, dinero que tuvo que poner el banco y respuestas fuera de plazo.

Usa un reloj que solo avanza cuando se le dice, así que la misma semilla cuenta siempre la misma historia.

Y el antifraude está medido, con clientes inventados, [contando también lo que no detecta](docs/es/FRAUD.md#cómo-de-bien-funciona).

La web se prueba en un navegador de verdad: un pago solo con el teclado, diez segundos sin respuesta, los avisos del antifraude y todas las
páginas en los cuatro idiomas, en claro y en oscuro, con 320 píxeles de ancho y contra las comprobaciones automáticas de WCAG 2.2 AA.
[Lo que eso no demuestra](docs/es/ACCESSIBILITY.md).

## Qué hay aquí

| Módulo | |
|---|---|
| `domain` | Dinero, IBAN, comparación de nombres, contabilidad por partida doble y plazos. Sin dependencias |
| `protocol` | Lo que se dicen los bancos y la cámara |
| `iso20022` | Esos mensajes en XML ISO 20022, validados con los esquemas oficiales |
| `bank` | Enviar y recibir pagos |
| `clearing` | La cámara de compensación |
| `fraud` | Las reglas del antifraude y por qué dijeron lo que dijeron |
| `postgres` | La contabilidad y los mensajes por enviar, en PostgreSQL |
| `apps` | Los programas: HTTP, configuración y quién puede hacer qué |
| `web` | La web, en Angular |
| `demo` | Todo en marcha con una orden |
| `failure-tests` | Un pago segundo a segundo, y la tormenta |

Java 25, Spring Boot, PostgreSQL, Kafka, Angular. `./gradlew check` lo comprueba todo.

[Diseño](docs/es/DESIGN.md) · [Antifraude](docs/es/FRAUD.md) · [Accesibilidad](docs/es/ACCESSIBILITY.md) · [Decisiones](docs/es/adr) · [Glosario](docs/es/GLOSSARY.md) · [Preguntas y respuestas](docs/es/FAQ.md)

## Licencia

[MIT](LICENSE). No cubre los esquemas de mensajes de `iso20022/src/main/resources/iso20022`: son los oficiales, los publica ISO 20022 y
siguen sujetos a sus condiciones.
