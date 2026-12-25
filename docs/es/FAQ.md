# Preguntas y respuestas

[In English](../FAQ.md)

## ¿Por qué se llama «Ten Seconds»?
Diez segundos es lo que tiene una transferencia inmediata europea para llegar o deshacerse, desde que el banco recibe la orden. El
proyecto trata de lo que pasa alrededor de ese límite y de ahí el nombre. «Segundos» también dice de entrada que esto va de
tiempo, no de otra lista de cuentas. Está en inglés porque las palabras del tema (*instant payment*, *time-out*) lo están en los
documentos oficiales.

## ¿Es un banco de verdad? ¿Está conectado a alguno?
No. Son dos bancos inventados, una cámara de compensación inventada y personas y dinero inventados. Las normas que sigue sí son
reales, y cada una cita el documento del que sale.

## ¿Por qué diez segundos y no cinco?
Existen los dos. Cinco es el objetivo; diez, el límite para que quien paga vuelva a tener su dinero. Entre medias, el banco de
quien cobra tiene hasta el segundo siete para contestar a la cámara, y su respuesta, hasta el nueve para llegar al banco de quien
paga. Están en [las normas que cumplimos](DESIGN.md#las-normas-que-cumplimos).

## Si no hay respuesta en diez segundos, ¿el pago ha fallado?
Aún no lo sabe nadie, y esa es la gracia. Quien paga recupera el dinero, pero el pago queda *sin confirmar*, no *rechazado*.
Se explica en la [decisión 3](adr/0003-late-confirmation.md).

## ¿Por qué la pantalla dice «no lo repitas»?
Porque el primer pago todavía puede completarse. Repetirlo podría ser pagar dos veces.

## ¿Qué pasa si dos respuestas se contradicen?
Al pago, nada: se queda como estaba, porque ningún programa puede saber cuál de las dos es la verdadera. La segunda respuesta se
guarda como incidencia, Operaciones la ve en su página y una persona lo averigua. Se explica en la
[decisión 5](adr/0005-messages-leave-through-the-database.md).

## Si pulso «Enviar» dos veces, ¿pago dos veces?
No. Cada orden lleva su propia clave, y la misma clave es el mismo pago.

## ¿Por qué decide un tercero y no los dos bancos?
Porque cualquier «recibido» entre dos bancos también se puede perder, y el «recibido» del «recibido», igual.
Se explica en la [decisión 4](adr/0004-the-clearing-system-decides-once.md).

## ¿Por qué el nombre solo se comprueba y no impide el pago?
Las normas europeas obligan al banco a avisar y dejan decidir al cliente. Un nombre que no coincide sí cuenta en
[el antifraude](FRAUD.md), que puede parar un pago si hay más señales.

## ¿Puedo saltarme la comprobación del nombre?
La página la hace siempre, y un programa que hable con el banco directamente tampoco puede saltársela: una orden cuyo nombre no se
comprobó, o se comprobó y luego se cambió, la comprueba el propio banco antes de que la miren las reglas del antifraude. La
comprobación es obligación del banco según el Reglamento (UE) 2024/886, no elección del cliente.

## ¿Por qué reglas y no inteligencia artificial para buscar el fraude?
Porque al cliente se le debe una explicación, y también a quien revise el caso meses después. «Lo dice el modelo» no lo es. Con
reglas, cada aviso dice qué se ha visto y qué comprobar, y [sabemos lo que se les escapa](FRAUD.md#cómo-de-bien-funciona).

## Si el antifraude se cae, ¿nadie puede pagar?
Los pagos de menos de 500 € salen, marcados como no comprobados. Los mayores esperan a que vuelva.

## ¿Quién puede estropear la red?
Solo quien haya entrado como Operaciones, desde la propia página del banco. La cámara y los antifraudes aceptan esas órdenes solo de
los bancos, que les envían un secreto que la configuración da a los tres programas. Se explica en la
[decisión 8](adr/0008-demo-controls-go-through-the-bank.md).

## ¿Por qué enseña el código que debería llegar a mi móvil?
Porque es una demostración y no hay móvil. En un banco real, el mensaje diría también cuánto y a quién, que es lo que permite al
cliente ver que alguien ha cambiado algo. Se explica en la [decisión 7](adr/0007-sign-in-and-one-time-codes.md).

## ¿Es accesible?
Ese es el objetivo, y [aquí está lo que se ha comprobado y lo que no](ACCESSIBILITY.md).

## ¿Cómo sabéis que funciona?
Con una prueba de miles de pagos mientras falla todo, que se comprueba al céntimo, y con diez fallos puestos a propósito en el
código para ver si las pruebas los notaban. Detectaron nueve; el décimo llevó a escribir una prueba más.

## ¿Está hecho con IA?
Sí, con un agente de programación. El diseño y las decisiones los ha revisado y aprobado el autor.

## ¿Por qué TypeScript sigue en la versión 6 si ya existe la 7?
Porque Angular 22 solo compila con TypeScript 6.0.x y la construcción rechaza cualquier otra. Dependabot propuso TypeScript 7 el mismo día
en que se activó; la construcción falló, así que esa versión mayor queda excluida en `.github/dependabot.yml` hasta que entre un Angular
que la acepte.
