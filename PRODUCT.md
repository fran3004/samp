# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Stack

Actualizado a Java 25 LTS + Spring Boot 3.5.16 con vistas renderizadas por Thymeleaf, HTML5, CSS3 y JavaScript sin framework de frontend. El diseño visual debe poder expresarse como plantillas Thymeleaf con CSS propio.

## Users

Comprador en Colombia, muchas veces desde el celular, que busca un producto y quiere encontrarlo y comprarlo fácilmente desde un solo lugar sin tener que recorrer decenas de tiendas por separado. Ve los precios en COP por defecto (el sistema los guarda en USD y convierte). El sitio es de acceso público para explorar y encontrar productos; las cuentas se usan para favoritos, alertas y preferencias. Hay además un administrador que gestiona tiendas, conectores y usuarios.

## Product Purpose

SAMP (Sistema Automatizado de Mejores Precios) es una aplicación web diseñada para facilitar la búsqueda y compra de productos desde un solo lugar, reuniendo múltiples tiendas en línea (Mercado Libre, Amazon, Temu, Falabella y AliExpress), normalizando sus datos y mostrando opciones claras con total transparencia: moneda, fecha de consulta, envío e impuestos conocidos y disponibilidad. El éxito es que una persona pueda encontrar lo que necesita sin navegar entre decenas de tiendas y dirigirse con confianza a comprar.

## Positioning

SAMP no oculta lo que no sabe. Un costo de envío o de impuestos desconocido se muestra como desconocido, nunca como cero, y nunca se llama "el más barato" a una oferta con costos faltantes (se rotula "menor precio publicado" o "total estimado incompleto"). Cada oferta muestra su tienda, moneda original, fecha de observación y si el dato es real o de demostración. Dos publicaciones solo se agrupan como "el mismo producto" cuando hay una regla verificable; si no, se muestran como "similares".

## Operating Context

Una persona escribe el producto o marca que necesita. SAMP consulta varias tiendas desde un único punto, normaliza lo que devuelven y muestra los resultados ordenados por total estimado en COP con acceso directo a la tienda oficial. Las ofertas guardan historial de precios. Un usuario registrado guarda favoritos y alertas; el administrador revisa ejecuciones de conectores y activa o desactiva tiendas.

## Capabilities and Constraints

- Búsqueda pública unificada por texto o marca, sin iniciar sesión.
- Presentación transparente de ofertas con precio publicado, envío, impuestos conocidos, total estimado y enlace externo seguro a la tienda. No hay checkout ni pagos dentro de SAMP.
- Cada tienda está marcada como real o de demostración y la interfaz debe mostrarlo.
- Moneda de referencia USD; visualización por defecto COP; idioma inicial español, con claves preparadas para inglés.
- Favoritos, alertas de precio, asistente IA con armador por presupuesto y panel de administración para tiendas, conectores, usuarios y catálogo.
- Las vistas son plantillas del servidor; los estados de carga, vacío, error y fallo parcial de tiendas deben existir.

## Brand Commitments

El nombre es **SAMP**. El equipo tiene un logo (imagen enviada por el usuario en el chat el 2026-11-17; el archivo aún no está en el proyecto). Es una marca en forma de «S» plegada en azul brillante (aprox. `#0B7BF2`) con un pliegue azul más profundo (aprox. `#1447C0`) que termina en turquesa (aprox. `#22E3D2`), junto al texto «SAMP» en mayúsculas anchas de color azul marino (aprox. `#0F1E2E`) y la leyenda «SISTEMA AUTOMÁTICO DE MEJORES PRECIOS» en gris azulado sobre fondo gris muy claro (aprox. `#F4F6F9`). Los colores del sitio pueden derivarse de él; los valores son estimados a ojo y deben confirmarse con el archivo. Nota: el logo dice «Automático» y la especificación dice «Automatizado»; falta decidir cuál es el nombre oficial. No hay otro requisito visual fijado.

Preferencia visual confirmada por el usuario (2026-11-17): SAMP debe verse y sentirse como una **tienda en línea moderna y confiable**, aunque no vende productos propios sino que reúne las ofertas de todas las tiendas. Debe poder sentarse al lado de **Apple y Nike** en calidad de acabado: mucho aire, fotografía de producto grande, animaciones **sutiles y rápidas**, detalles cuidados y señales de confianza (tienda, moneda, fecha y tipo de dato siempre visibles). Esta preferencia sustituye a las direcciones temáticas exploradas (billetes, cartera de boletos, mapa de metro, etc.).

## Evidence on Hand

- Documentos del proyecto: `docs/referencias/Especificacion_Tecnica_SAMP.pdf`, `docs/superpowers/specs/2026-11-17-samp-design.md`, `docs/superpowers/plans/2026-11-17-samp-implementation.md`.
- Datos reales disponibles vía Open Food Facts Prices (por ejemplo, el GTIN 3017620422003 devuelve precios por ubicación) y datos de demostración de las tres APIs gratuitas.
- No hay clientes, testimonios, reseñas, prensa, métricas de uso ni fotografías propias. No se deben inventar.

## Product Principles

1. Transparencia antes que atractivo: tienda, moneda, fecha y tipo de dato (real o demostración) siempre visibles junto a cada precio.
2. Lo desconocido se muestra como desconocido, nunca como cero ni como ventaja.
3. Equivalencia con reglas verificables; lo que no se puede confirmar es "similar".
4. El buscador es lo primero, y la confianza en el resultado se demuestra en cada resultado, no en un texto aparte.
5. Pensado primero para el celular de un comprador en Colombia.

## Accessibility & Inclusion

Diseño responsive (celular, tableta y escritorio), uso completo con teclado, foco visible, mensajes claros en español y estados de carga, vacío y error. No hay un estándar formal exigido más allá de la spec del proyecto.
