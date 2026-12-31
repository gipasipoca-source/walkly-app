# L'always-on nei file .face (Walkly-Tutto-4 e -5.face)

Scritto da `pack_two` in kit.py, riletto da sempre.py (che lo disegna con dati di prova).

## Cosa cambia rispetto a un file con una sola schermata
- `0x1C` (byte): 2 schermate invece di 1. `0x1E` (byte): 4 = c'è l'always-on.
- `0x20` e `0xAC` (u32): posizione dell'anteprima, una sola, sempre in fondo. Come prima.
- Due intestazioni da 88 byte: `0xA8` quella normale, `0x100` l'always-on. Le tabelle partono da `0x158`, non più da `0x110`.
- Intestazione: `+0` u32 0; `+4` u32 anteprima (schermata normale) oppure `0xFFFFFFFF` (always-on); poi da `+8` dieci coppie u32 (numero di righe, posizione della tabella).
- Riga di tabella, 16 byte: u32 numero, u32 0, u32 posizione dei dati, u32 lunghezza. Dati allineati a 4.
- Ordine nel file: intestazioni, tutte le tabelle (normale, poi always-on), dati della normale, dati dell'always-on, anteprima.

## Schermata normale
- Coppia 0: una riga, che indica main.lua (`0x05000000 + indice`). Qui la tabella viene PRIMA di quella dei file.
- Coppia 5: i file lua/*, scritti come sempre (u32 lunghezze, 16 byte zero, nome, dati).

## Always-on (niente Lua, solo pezzi nativi)
- Coppia 0: elementi dal fondo in su, 16 byte: u32 bersaglio, i16 x, i16 y, 8 byte zero.
- Coppia 2: immagini, `00 04 00 00`, u16 largo, u16 alto, u32 lunghezza, RLE BGRA uguale all'anteprima.
- Coppia 3: liste, `00 n 04 00`, u16 largo, u16 alto, u32 somma, n u32 lunghezze, n blocchi RLE.
- Coppia 7: numeri (20 byte: u16 dato, u8 cifre, u8 0x10 + allineamento + 4 se con gli zeri davanti, u32 0, u32 lista, 8 byte zero) e disegni per valore (u16 dato, u8 0, u8 0x20, u32 0, u32 lista, u32 0x200, poi i valori u32).

Per cambiare i file della schermata normale basta spostare di pari passo le posizioni assolute: righe delle tabelle 0, 2, 3, 5 e 7, `0x20` e `0xAC`. I dati dell'always-on non contengono posizioni.

## Colori, icone, luna (dalla Tutto 5)
- Le parti colorate di giorno lo sono anche qui, attenuate, e si ricolorano. Le icone stanno in immagini proprie: `0x02000001` e le liste segnate con icon=True. L'elenco è in icone.json, voce "always".
- Un pezzo nativo legge un solo dato. Per sole o luna servono ora e tramonto insieme: `Always.stack` sovrappone strati, e ognuno decide i casi in cui basta il suo dato. Il passaggio avviene a ore intere (tramonto 16:48: luna dalle 17); l'alba è ricavata dal tramonto.
- Poco nuvoloso è una nuvola sopra il sole o la luna; il tempo coperto li nasconde.

## Quanto è sicuro
Xiaomi non lo documenta. Struttura letta da: 12 watchface con always-on fatte per il Redmi Watch 6 (christiancabrero/redmi-watch-6-watchfaces-pack), una per Band 9 con Lua di giorno e always-on nativo, le note di aadct/vela-band-facekit ("AOD does not run Lua"). Sul Redmi Watch 6 di Flash l'always-on funziona (Tutto 4 e 5, 31 dicembre 2026), con luna e colori. Dal suo video: i minuti del sonno (0x2800) arrivano sempre a 0 e i chilometri (0x2118) sono solo interi, troncati. Quindi non usarli: del sonno si mostrano solo le ore.

## Niente salti fra le due schermate (dalla Tutto 6)
Richiesta di Flash: passando dall'always-on alla schermata normale niente deve spostarsi. Si disegnano insieme con la classe `Twin` di kit.py, che mette ogni pezzo nello stesso punto e con la stessa misura; nell'always-on cambia solo la luce (72%).
- I pezzi nativi non sanno spostarsi secondo la lunghezza di un altro: numeri ancorati a un bordo, unità accanto al nome, giorno, data e mese in tre punti fissi, niente punto delle migliaia.
- `Twin.absent` mette i trattini al posto dello zero per i dati non misurati.
- Controllo: schermata normale moltiplicata per 0,72 meno always-on (sempre.py). Devono restare solo secondi, chilometri, obiettivo e minuti del sonno.
