# Módulo de Pedidos en Cajapos

## Resumen de arquitectura
- Colecciones de Firestore bajo cada cuenta:
  - `users/{uid}/orders/{orderId}` (id canónico `ord_{orderNumber}_{createdAtMs}`)
  - `users/{uid}/order_items/{itemId}` (id canónico `{orderCloudId}_{index}`)
- Tablas locales en Room (versión 32, `MIGRATION_31_32`): `orders` y `order_items`.
- Sincronización inmediata y transaccional (`recordOrderAtomically`, `updateOrderStatusAtomically`, `recordSaleAtomically` con `linkedOrderCloudId`).
- Escucha en vivo (`ordersListener`) y reconciliación al abrir la app (`reconcileOrdersOnStart`). Sin temporizadores de pedidos.

## Estados y transiciones
- `status`: `PENDIENTE`, `EN_REVISION`, `ENTREGADO`, `CANCELADO`.
- `paymentStatus`: `POR_COBRAR`, `COBRADO`.
- Transiciones válidas:
  - `PENDIENTE` → `EN_REVISION` → `ENTREGADO`
  - `PENDIENTE` → `CANCELADO`
  - `EN_REVISION` → `CANCELADO`
  - `ENTREGADO` y `CANCELADO` son estados finales.

## Notificaciones con la app cerrada (Pendiente / paso aparte)
En esta versión los avisos funcionan con la app abierta (banner flotante) o viva en segundo plano (canal local `order_ready_channel`, marcado con `readyNotifiedAtMs` para evitar avisos repetidos).

Para recibir notificaciones **push con la app cerrada** se deberá agregar en una etapa futura:
1. Firebase Cloud Messaging (FCM) en el cliente Android y registro del token por dispositivo/usuario con rol de caja (`ADMIN`, `SUPERVISOR`, `CASHIER`).
2. Una Cloud Function que escuche cambios en `users/{uid}/orders/{orderId}` y envíe la notificación push cuando `status` pase a `ENTREGADO` (o `EN_REVISION`) y `readyNotifiedAtMs == 0`.
