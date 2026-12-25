# 1. Una sola aplicación de banco, arrancada dos veces

- Estado: aceptada
- Fecha: 24/12/2026
- [In English](../../adr/0001-one-bank-application-run-twice.md)

## Contexto
Un pago inmediato necesita dos bancos que no se fíen de la memoria del otro. Una aplicación con los dos dentro permitiría un atajo
(una tabla común, una transacción para ambos lados) que escondería justo el problema del que trata el proyecto.

## Decisión
Una única aplicación `bank` arrancada dos veces, cada una con su base de datos y su identidad. Solo se mandan mensajes.

## Consecuencias
- No hay transacciones repartidas: se ponen de acuerdo con mensajes, repeticiones que no hacen daño y conciliación, como los
  bancos de verdad.
- Un solo código que mantener, y los dos papeles, pagar y cobrar, siempre probados.
- Hay más que arrancar que con una sola aplicación. La demostración lo hace con una orden.
