# 3. Una confirmación que llega cuando ya se devolvió el dinero

- Estado: aceptada por el autor al empezar la fase 1
- Fecha: 24/12/2026
- [In English](../../adr/0003-late-confirmation.md)

## Contexto
A los 10 s sin respuesta, el banco de quien paga libera el dinero y avisa al cliente, pero no puede dar el pago por rechazado. Si
después llega un sí, quien cobra tiene el dinero y quien paga puede haberlo gastado. El reglamento solo obliga a informar al
cliente; lo demás queda en manos del banco (EPC004-16 2025 v1.1, 1.4 paso 8, y anexo III).

## Opciones
1. **No hacer caso.** El banco pierde el importe en silencio: la cámara ya lo ha descontado de su garantía.
2. **Cobrar siempre al cliente.** Es sencillo, pero puede dejarle en un descubierto que no ha causado.
3. **Cobrar si hay saldo; si no, lo pone el banco.** Lo que falta va a la cuenta «confirmaciones tardías por recuperar».

## Decisión
La opción 3. En una sola transacción: el pago pasa a `COMPLETED_LATE`; se cobra al cliente si le llega el saldo disponible; si no,
se apunta el importe entero en la cuenta por recuperar para que lo revise una persona. En los dos casos se informa al cliente.

A los 10 s el cliente lee «aún no sabemos si ha llegado; vuelves a tener el dinero, pero el pago todavía puede completarse: no lo
repitas», nunca «el pago ha fallado».

## Consecuencias
- La contabilidad cuadra siempre, y lo que se le debe al banco se ve en vez de perderse.
- Que un banco pueda cobrar después de haber liberado el dinero depende de su contrato con el cliente. Esto es una decisión para el
  modelo, no un consejo legal.
