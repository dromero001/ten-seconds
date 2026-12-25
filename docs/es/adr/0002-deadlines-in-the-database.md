# 2. Los plazos viven en la base de datos, no en un temporizador

- Estado: aceptada
- Fecha: 24/12/2026
- [In English](../../adr/0002-deadlines-in-the-database.md)

## Contexto
A los diez segundos sin respuesta hay que liberar el dinero de quien paga (EPC004-16 2025 v1.1, 4.2.3 D). Un temporizador en
memoria se pierde si el proceso se para en el segundo seis, y el dinero del cliente se queda bloqueado.

## Decisión
El plazo se guarda con el pago, en la transacción que reserva el dinero. Un proceso lee la lista de los vencidos sin bloquearlos y
luego abre una transacción para cada uno, que bloquea el pago y vuelve a mirar su estado. La respuesta y el plazo compiten por ese
mismo bloqueo, así que gana exactamente uno. La marca de tiempo la pone una sola vez el banco de quien paga. El reloj es
sustituible: las pruebas adelantan la hora, no esperan.

## Consecuencias
- Tras un reinicio, los pagos vencidos se cierran enseguida. Un pago con problemas no detiene a los demás.
- Varias copias del programa pueden repartirse el trabajo; a veces dos mirarán el mismo pago, y la segunda no hará nada.
- La precisión depende de cada cuánto se mira: cada 50 ms.
