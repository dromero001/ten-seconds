# 7. La sesión en una cookie y un código para cada pago

- Estado: aceptada
- Fecha: 25/12/2026
- [In English](../../adr/0007-sign-in-and-one-time-codes.md)

## Contexto
Haber entrado no basta para mover dinero: quien encuentre la sesión abierta, o cambie el destinatario por el camino, podría pagarse a
sí mismo. Las normas europeas piden un código ligado al importe y al destinatario, un límite de intentos fallidos y cerrar la sesión a
los cinco minutos sin nadie delante (Reglamento (UE) 2018/389, artículos 4 y 5).

## Decisión
- **Sesión**: una cookie que la página no puede leer (`HttpOnly`, `SameSite=Strict`), guardada por el banco. No un token en el
  almacenamiento del navegador, que se podría llevar cualquier script de la página. Lo que cambia algo necesita además un testigo que solo
  recibe nuestra página.
- **Código**: seis cifras, para una cuenta, un destinatario, un nombre y un importe. Tres intentos, cinco minutos, un pago. Ese mismo
  pago se puede volver a enviar con él, para que una respuesta perdida o un aviso del antifraude no obliguen a pedir otro.
- **Cinco contraseñas mal** cierran la puerta un cuarto de hora a ese usuario.
- **Cada uno lo suyo**: a la cuenta de otra persona se contesta como si no existiera.
- La página también cuenta los minutos sin nadie delante, porque pregunta novedades por su cuenta y eso mantendría la sesión abierta.

## Consecuencias
- El código sale en la pantalla: esto es una demostración. En un banco real iría al móvil con el importe y el destinatario, y ahí es
  donde el cliente vería que algo ha cambiado.
- Cualquiera puede cerrarle la puerta a otra persona un cuarto de hora equivocándose de contraseña. Un banco real lo combinaría con el
  origen de los intentos.
- La página puede pedir todos los códigos que quiera: en la demostración no cuestan nada. Un banco real, que los manda a un móvil, los
  limitaría por cliente y hora.
- La sesión del banco caduca a los cinco minutos de la última petición, y la página pregunta novedades por su cuenta, así que es la
  página la que cuenta los minutos sin nadie delante y cierra. Un banco real cerraría además la sesión pasado un tiempo absoluto,
  haga lo que haga la página.
- Las sesiones, los códigos y los intentos están en memoria: al reiniciar el banco, todos tienen que volver a entrar. Lo que tiene
  que durar, dura: cada pago guarda quién lo ordenó y con qué código, y cada intento de entrar, fallido o no, se escribe en la base
  de datos. Operaciones ve los fallidos del último día.
