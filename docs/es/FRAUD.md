# El antifraude

[In English](../FRAUD.md)

## En qué se fija

| Motivo | Cuándo | Puntos |
|---|---|---|
| `HIGH_AMOUNT_TO_NEW_PAYEE` | 1.000 € o más, contando lo enviado ese día a la misma persona, a alguien a quien se pagó por primera vez hace menos de un día, o nunca | 40 |
| `NAME_DOES_NOT_MATCH` | El banco de quien cobra dijo que la cuenta no está a ese nombre | 40 |
| `MONEY_PASSING_THROUGH` | Han entrado 500 € o más en un día y está saliendo el 90 % | 40 |
| `MOST_OF_THE_BALANCE` | 300 € o más que son al menos el 80 % del saldo | 30 |
| `MANY_PAYMENTS` | El quinto pago en diez minutos, o uno posterior | 30 |

Desde 60 puntos, el cliente lee los motivos, cada uno con algo que comprobar, y decide. Desde 100, el pago no sale. Ningún motivo
basta por sí solo. Los números están en un único sitio, `Rules.CURRENT`, y llevan versión.

Un aviso leído vale para esa orden, durante un cuarto de hora, y solo si las reglas volverían a decir lo mismo. El mismo importe a
la misma persona con otra clave de orden es un aviso nuevo: leer uno no abre la puerta a repetir el pago.

## Cómo de bien funciona

Con clientes **inventados**: 20.000 personas durante tres meses. Sus costumbres, y los trucos de quien las engaña, son suposiciones
escritas antes de mirar el resultado. **Esto no dice nada del fraude real**; enseña qué ven estas reglas y qué no.

| Qué era | Pagos | Avisados | Parados | Detectado, en pagos | Detectado, en dinero |
|---|---|---|---|---|---|
| `HONEST` | 304855 | 1404 | 41 | 0,5 % | 8,6 % |
| `FAKE_BANK_CALL` | 60 | 31 | 17 | 80,0 % | 83,5 % |
| `FAKE_SALE` | 65 | 0 | 0 | 0,0 % | 0,0 % |
| `STOLEN_ACCESS` | 399 | 67 | 7 | 18,5 % | 18,7 % |
| `BORROWED_ACCOUNT` | 68 | 51 | 1 | 76,5 % | 82,9 % |

De arriba abajo: pago honrado, llamada de un falso banco, venta falsa, acceso robado a la cuenta y cuenta prestada para mover dinero
de otros. Una prueba vuelve a calcular estas cifras y falla si esta página dice otra cosa.

Lo que dicen:

- **Una venta falsa no se detecta nunca.** Se parece a cualquier compra: un importe medio a alguien nuevo. Para verla hace falta algo
  que estas reglas no tienen, como las quejas de otros clientes sobre la misma cuenta.
- **Con el acceso robado, los primeros pagos pasan.** Se detecta el quinto en diez minutos, si además hay otra cosa rara. El banco
  le dice al antifraude cuántos lleva enviados, así que el quinto se ve aunque sus eventos no hayan llegado todavía.
- **Un importe grande en partes cuenta como uno entero** (reglas 2026-12-26): tres pagos de 400 € a la misma persona nueva en un día
  son 1.200 € para la primera regla. No cambió ninguna cifra de la tabla, porque nadie en el conjunto inventado paga así; está
  porque el fraude real sí lo hace.
- **Ocho de cada nueve avisos van a clientes honrados**, aunque solo se molesta en uno de cada doscientos pagos honrados. El fraude es
  poco frecuente, así que siempre ocurre; por eso el aviso pregunta y explica en vez de acusar.
- **La llamada del falso banco y la cuenta prestada, las de pagos más grandes, se detectan tres de cada cuatro veces o más.** En la
  llamada, además, ayuda una pregunta tranquila: hay alguien al teléfono metiendo prisa al cliente.

No hemos ajustado las reglas para mejorar la tabla: con datos inventados por nosotros, eso solo sería hacer trampa.

## Cuando dice que no

Un pago parado no se puede forzar desde la página: al cliente se le dice que el dinero sigue en su cuenta y que, si nos equivocamos,
llame a su banco, donde una persona puede mirar la decisión guardada y al cliente. En esta demostración nadie coge el teléfono. El
mismo pago se puede volver a intentar más tarde, y saldrá cuando haya cambiado lo que miran las reglas: el nombre comprobado, la
persona ya no nueva, menos pagos en los últimos minutos.

## Cuando no contesta

El banco espera 300 ms. Después, un pago de menos de 500 € sale y queda marcado como no comprobado; uno mayor no sale, y se le dice
al cliente que lo intente más tarde.

## Explicar una decisión meses después

Cada respuesta se guarda con todo lo que vieron las reglas, su versión y el resultado, y la base de datos no deja que nadie la cambie.
Los mismos datos y la misma versión dan siempre el mismo resultado: lo comprueba una prueba.
