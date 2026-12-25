# 8. Los mandos de la demostración pasan por el banco

- Estado: aceptada
- Fecha: 25/12/2026
- [In English](../../adr/0008-demo-controls-go-through-the-bank.md)

## Contexto
Operaciones puede estropear la red (retrasar, perder o duplicar mensajes en la cámara) y silenciar un antifraude, para enseñar qué
hacen entonces los bancos. Hasta ahora la página llamaba directamente a la cámara y al antifraude, y esos dos aceptaban la llamada de
cualquiera: cualquier cliente, o cualquier programa del ordenador, podía silenciar el antifraude de los dos bancos. Las preguntas al
antifraude también estaban abiertas: cualquiera podía preguntarle, y cada pregunta se guarda para siempre.

## Opciones
1. **Dejarlos abiertos.** Es una demostración. Pero también es una demostración de cómo debería ser un banco, y un antifraude que
   cualquiera puede apagar no lo parece.
2. **Dar a la cámara y al antifraude su propio inicio de sesión.** Más usuarios, más páginas, más que explicar.
3. **Que solo les hablen los bancos, con un secreto compartido por configuración, y que el banco pregunte a Operaciones quién es.**

## Decisión
La opción 3. El banco ofrece los mandos en `/api/operations`, solo para el rol de Operaciones y con el testigo de la página; los
reenvía a la cámara y a su antifraude con la cabecera `X-Demo-Controls`, cuyo valor sale de la configuración de los tres programas
(`controls.secret`). Esos dos rechazan sin ella las averías, el silencio y las preguntas al antifraude. Queda abierto lo que tiene
que estarlo: los mensajes entre los programas (los límites conocidos del diseño dicen por qué) y su estado de salud.

La demostración que arranca con una orden inventa el secreto cada vez que arranca. Docker Compose lo escribe en el fichero: nada de
lo que hay ahí es un secreto digno de ese nombre, porque los programas solo escuchan en el ordenador donde corren.

## Consecuencias
- La página solo habla con su propio banco: la política de seguridad de contenido no permite nada más, y la cámara y el antifraude
  ya no necesitan saber qué páginas existen.
- Un programa del mismo ordenador sigue pudiendo leer y cambiar el dinero inventado en las bases de datos, y los mensajes entre los
  programas siguen sin firma. El secreto cierra los mandos, no lo demás.
