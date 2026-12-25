# 6. El antifraude es un programa aparte, alimentado por eventos

- Estado: aceptada
- Fecha: 25/12/2026
- [In English](../../adr/0006-fraud-check-apart-fed-by-events.md)

## Contexto
Las reglas necesitan el historial del cliente y no pueden ser nunca el motivo de que nadie pueda pagar. Además, cambiarán mucho más a
menudo que la contabilidad.

## Opciones
1. **Dentro del banco, leyendo sus tablas.** Siempre al día. Pero una consulta lenta frena los pagos, y cada cambio de una regla es una
   versión nueva del programa que guarda el dinero.
2. **Aparte, pidiendo el historial al banco cada vez.** Dos llamadas más dentro de los diez segundos.
3. **Aparte, con su propia copia del historial, alimentada por los eventos del banco.** Contesta desde su base de datos.

## Decisión
La opción 3, uno para cada banco. El banco escribe cada evento en la transacción que lo causa y después lo publica en Kafka, con la
cuenta como clave para que los eventos de cada cuenta se lean en orden. El antifraude los guarda, una vez cada uno.

El banco pregunta antes de reservar, sin ninguna transacción abierta, y luego vuelve a mirar lo que comprueba él mismo (la clave, el
importe, las cuentas, el saldo, que puede haber cambiado); la respuesta del antifraude no se pide dos veces. Espera 300 ms. Lo que dijo la comprobación del nombre se toma de la memoria del propio banco, no de la pantalla; y si el cliente se
la saltó, o pagó a un nombre distinto del comprobado, el banco pregunta por su cuenta antes de juzgar la orden.

## Consecuencias
- Con Kafka o el antifraude caídos se sigue pagando, con los límites que explica [el antifraude](../FRAUD.md#cuando-no-contesta). Los
  eventos esperan en la base de datos del banco.
- El historial va un momento por detrás. Varios pagos ordenados en el mismo segundo pueden no verse entre ellos, y quien ha robado un
  acceso los ordena justo así. Por eso el banco envía con cada pregunta su propio recuento de pagos de ese cliente en los últimos
  minutos, y el antifraude usa el mayor de los dos.
- Un evento puede llegar dos veces y no debe contar dos veces. De eso se encarga la base de datos.
- Los eventos llevan cuentas e importes, nunca nombres.
- El tema es del antifraude, que lo lee: lo crea, con sus particiones, y el banco solo escribe. Un banco que arranque antes que su
  antifraude encuentra el tema creado en su primer evento con lo que el broker tenga por defecto; el antifraude sube después las
  particiones a su número al arrancar. En Docker Compose los antifraudes arrancan con la cámara, antes que los bancos.
- La pregunta lleva la clave de la orden, y un aviso aceptado por el cliente solo cuenta para esa clave: no sirve para repetir el
  pago.
