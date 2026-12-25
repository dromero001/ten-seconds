# 4. La cámara decide una vez; quien no tiene respuesta, pregunta

- Estado: aceptada
- Fecha: 24/12/2026
- [In English](../../adr/0004-the-clearing-system-decides-once.md)

## Contexto
Con mensajes que se pueden perder, los dos bancos no pueden ponerse de acuerdo hablando entre ellos: por muchas confirmaciones que
se añadan, la última siempre puede ser la que se pierda. Alguien tiene que ser la referencia.

## Decisión
La cámara fija el resultado de cada pago en una transacción y no lo cambia nunca. Los mensajes solo difunden ese resultado. El
banco que no tiene respuesta pregunta desde el segundo nueve (EPC004-16 2025 v1.1, 4.2.3 D), cada vez más despacio y todo el tiempo
que haga falta, y siempre recibe la misma contestación.

Si un banco pregunta por un pago que nunca llegó, la cámara lo cierra como rechazado antes de contestar. Si la orden aparece más
tarde, retrasada por el camino, ya no sigue adelante.

El banco de quien cobra dice que sí, pero solo entrega el dinero cuando sabe que su sí llegó a tiempo.

## Consecuencias
- Perder un mensaje, sea cual sea, solo cuesta tiempo.
- Mientras la cámara esté caída, los pagos dudosos siguen dudosos. Ningún banco adivina.
- La cámara solo admite de cada banco lo que le toca decir: una orden gasta la cobertura del banco que la envía, y solo el banco
  de quien cobra puede contestar por su cliente. Lo demás se rechaza como no válido y no se vuelve a enviar.
