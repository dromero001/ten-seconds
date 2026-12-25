# Accesibilidad

[In English](../ACCESSIBILITY.md)

El objetivo es WCAG 2.2, nivel AA. **Es un objetivo, no un certificado**: no lo ha auditado nadie.

## Lo que se ha hecho

- Todo se puede usar solo con el teclado, y el foco va a lo que ha cambiado: una página nueva, el resultado de una comprobación, un
  aviso.
- Cada paso dice dónde está con un título. El final de un pago se anuncia sin tener que buscarlo.
- Los errores se explican con palabras, señalan el campo del que vienen y no se pierde nada de lo escrito.
- Ningún estado se dice solo con el color. El claro y el oscuro siguen al sistema.
- Funciona con 320 píxeles de ancho, que es también como se ve con la letra cuatro veces más grande en una pantalla normal. Solo la
  tabla del personal del banco se desplaza de lado.
- Antes de cerrar la sesión por seguridad se avisa con un minuto, y basta un botón para seguir.
- Palabras sencillas. «Aún no sabemos si ha llegado», no «estado UNCONFIRMED».

## Lo que comprueban las pruebas

Con cada cambio, en un navegador de verdad: un pago entero solo con el teclado; todas las páginas y los momentos difíciles de un pago
contra las reglas automáticas de axe, en claro y en oscuro; todas las páginas en los cuatro idiomas; y que nada se salga a 320
píxeles.

Han servido. Encontraron que el aviso de arriba quedaba fuera de todas las zonas de la página, que el resultado de un pago había dejado
de ser un título y que a quien escribía más deprisa de lo que contestaba el banco se le decía que un IBAN bueno estaba mal.

## Lo que falta

- **No lo ha probado nadie que use un lector de pantalla a diario.** Las reglas automáticas solo encuentran una parte de los problemas.
- Un repaso a mano con NVDA y VoiceOver, y con control por voz.
- El euskera y el francés se han contrastado con diccionarios, bancos terminológicos oficiales y páginas de bancos reales, pero aún no
  los ha revisado nadie que los hable. Una mala traducción también es una barrera, así que la web lo dice.
