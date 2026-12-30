package com.tether.app.protocol.i18n.ptbr

import com.tether.app.protocol.i18n.PtTable

/** pt-BR entries for core/designsystem. Keep each function at 400 entries or fewer (JVM method size). */
internal fun PtTable.ptBrDesignsystem() {
    text("Back", "Voltar")
    text("Catching up…", "Sincronizando…")
    text("Collapsed", "Recolhido")
    text("Command {index}: {command}", "Comando {index}: {command}")
    text("Expanded", "Expandido")
    text("Not downloaded. Connect to load", "Não baixado. Conecte para carregar")
    text("OFF", "DESATIVADO")
    text("ON", "ATIVADO")
    text("Offline. Showing saved copies", "Offline. Mostrando cópias salvas")
    text("Older turns not downloaded", "Turnos antigos não baixados")
    text("Open", "Aberto", ctx = "state")
    text("Exit full screen", "Sair da tela cheia")
    text("Full screen", "Tela cheia")
    text("Mute", "Desativar som")
    text("Unmute", "Ativar som")
    text("Pause", "Pausar")
    text("Play", "Reproduzir")
    text("Reconnecting…", "Reconectando…")
    text("Saved copy", "Cópia salva")
    text("Saved copy · updated {age}", "Cópia salva · atualizada {age}")
    text("Seek", "Posição do vídeo")
    text("Show less", "Mostrar menos")
    text("Show more", "Mostrar mais")
    text("These commands contain characters outside plain ASCII (invisible, text-reordering or look-alike letters), shown below as highlighted U+XXXX codes. Commands rarely need them: treat this as suspicious.", "Estes comandos contêm caracteres fora do ASCII simples (invisíveis, que reordenam o texto ou letras parecidas com outras), mostrados abaixo como códigos U+XXXX destacados. Comandos raramente precisam deles: trate isto como suspeito.")
    text("Was running", "Estava em execução")
    text("Was waiting on you", "Estava aguardando você")
    text("{hours} hr ago", "há {hours} h")
    text("{minutes}m {remainder}s", "{minutes} min {remainder} s")
    text("{seconds}s", "{seconds} s")
    plural("Copied text has {n} hidden control character, drawn as {token}", "Copied text has {n} hidden control characters, drawn as {token}", "O texto copiado tem {n} caractere de controle oculto, mostrado como {token}", "O texto copiado tem {n} caracteres de controle ocultos, mostrados como {token}", ptZero = "O texto copiado tem {n} caracteres de controle ocultos, mostrados como {token}")
    plural("Show {count} more line", "Show {count} more lines", "Mostrar mais {count} linha", "Mostrar mais {count} linhas", ptZero = "Mostrar mais {count} linhas")
    plural("{count} token", "{count} tokens", "{count} token", "{count} tokens", ptZero = "{count} tokens")
}
