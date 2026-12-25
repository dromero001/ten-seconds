# Glosario

[In English](../GLOSSARY.md)

| Término | En el código | Significa | No confundir con |
|---|---|---|---|
| Quien paga / quien cobra | *payer / payee* | Quien envía y quien recibe el dinero (*originator* / *beneficiary* en los documentos del EPC) | |
| Verificación del beneficiario | *verification of payee, VoP* | Preguntar al banco de quien cobra si el nombre y el IBAN van juntos, antes de autorizar | El antifraude, que es nuestro y mira el comportamiento |
| Coincidencia parcial | *close match* | Una diferencia pequeña; se enseña el nombre registrado | Coincidencia |
| Marca de tiempo | *time stamp* | El momento en que el banco de quien paga recibió la orden autorizada; todos los plazos cuentan desde ahí | Cuando el cliente empezó a escribir |
| Reserva | *reservation* | Dinero apartado en la contabilidad, aún sin cobrar | Cargo |
| Garantía | *cover* | Dinero que un banco tiene apartado en la cámara | Reserva |
| Cámara de compensación | *clearing system* | Quien pasa los mensajes entre bancos y decide cómo acaba cada pago | Banco |
| Confirmación | *confirmation* | La respuesta del banco de quien cobra: sí o no | Acuse de recibo técnico; el código de un solo uso |
| Código de un solo uso | *one-time code* | Seis cifras que el cliente escribe para confirmar un pago; lo que un banco real mandaría al móvil | Confirmación |
| Sin confirmar | *unconfirmed* | Pasaron diez segundos sin respuesta. No se sabe cómo acabó | Rechazado |
| Completado tarde | *completed late* | Confirmado cuando ya se había devuelto el dinero a quien paga | Completado |
| Bandeja de salida | *outbox* | Mensajes guardados con la operación que los causa y pendientes de enviar | |
