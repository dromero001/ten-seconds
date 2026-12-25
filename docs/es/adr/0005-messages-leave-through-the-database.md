# 5. Los mensajes salen por la base de datos, ya escritos

- Estado: aceptada
- Fecha: 24/12/2026
- [In English](../../adr/0005-messages-leave-through-the-database.md)

## Contexto
Reservar el dinero y avisar a la cámara son dos cosas distintas, y el proceso se puede parar entre las dos. Si el mensaje sale
antes, puede hablar de un pago que no existe; si sale después, puede no salir nunca.

## Opciones
1. **Enviar dentro de la transacción.** Si la transacción falla, el mensaje ya no se puede recoger.
2. **Enviar después.** Una parada entre medias pierde el mensaje.
3. **Escribir el mensaje en la misma transacción y que lo envíe otra tarea.** Una parada entre medias lo envía otra vez.

## Decisión
La opción 3, en una tabla de la base de datos de cada programa. Se guarda el texto ISO 20022 definitivo, no los datos para
construirlo: lo enviado se puede leer después tal como fue, y reenviarlo es enviar lo mismo. Si un mensaje no se puede entregar, se
vuelve a intentar, cada vez más despacio, hasta cada dos segundos, y se abandona a los cincuenta intentos: para entonces pasa algo
que insistir no arregla. Si quien lo recibe lo rechaza por no ser válido, queda marcado con la respuesta que obtuvo y no se
reenvía. Operaciones ve cuántos mensajes han acabado de una forma o de otra.

Un mensaje que llega y contradice lo que su lector ya sabe (un pago completado que ahora dicen rechazado, una liquidación de un pago
que nunca llegó) no es un error que el emisor deba reintentar para siempre: el lector deja el pago como estaba, guarda el mensaje
como incidencia para que lo mire una persona y contesta que lo ha leído.

`pacs.002` sirve para tres cosas distintas: la respuesta del banco de quien cobra, el resultado para el banco de quien paga y el
aviso para el de quien cobra. Cuál es viaja en la cabecera `Message-Role`, como hace cada cámara en su propio sobre.

## Consecuencias
- Un mensaje puede llegar dos veces, nunca ninguna mientras haya quien lo reciba. A quien lo lee no le puede importar, y no le
  importa.
- Para esto no hace falta Kafka, y la fase 1 tiene una pieza menos que arrancar.
- Los mensajes enviados se quedan en la tabla. Limpiarlos está por hacer.
