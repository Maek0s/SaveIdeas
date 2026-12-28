# Doblez, la mascota

Doblez es un dibujo propio de SaveIdeas: una hoja con la esquina doblada. Se dibuja con código en
[`Mascot.kt`](../notebook/src/commonMain/kotlin/com/maek0s/saveideas/ui/Mascot.kt), sin imágenes ni bibliotecas
nuevas.

| Estado de la idea | Qué hace |
| --- | --- |
| Sin enviar | Espera y parpadea |
| Enviando | Lanza un avión de papel |
| En desarrollo | Teclea |
| Comprobando | La revisa con una lupa |
| Por probar | Saluda junto a una casilla |
| Necesita tu atención o el envío falló | Se preocupa |
| Completada | Salta con confeti |

En el cuaderno vacío está quieto, para no redibujar sin parar la pantalla principal.

No se usa ningún logo ni personaje de Claude o Codex. Si el sistema desactiva las animaciones, Doblez se queda
quieto.

## Por qué no el icono de Claude o de Codex

Consultado en diciembre de 2026. Es un resumen para decidir, no asesoramiento legal.

- **Claude.** Anthropic permite decir en texto que un producto funciona con Claude Code, pero usar sus nombres o
  logos de otra forma requiere permiso por escrito ([Claude Code: Legal and compliance](https://code.claude.com/docs/en/legal-and-compliance)),
  y sus [normas de marca](https://www.anthropic.com/legal/trademark-guidelines) no admiten ninguna alteración:
  ni color, ni proporción, ni «de otro tipo». Animarlo como mascota no encaja sin ese permiso.
- **Codex.** La [página de marca de OpenAI](https://openai.com/brand/) también limita el uso del logo y no permite
  modificarlo. Este punto sale de resultados de búsqueda: la página no se pudo abrir desde el entorno de desarrollo.
- **La mascota de Claude Code** también identifica un producto de Anthropic, así que un dibujo parecido tiene el
  mismo problema.

Para usar alguno de esos logos haría falta pedir permiso a su propietario antes.
