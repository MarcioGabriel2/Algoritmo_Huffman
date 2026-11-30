import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Compressor de Huffman para arquivos BINARIOS (funciona com .pptx, imagens, etc).
 *
 * Compilar: javac Huffman.java
 * Uso:
 *   java Huffman codificar   entrada saida.huf
 *   java Huffman decodificar entrada.huf saida
 *   java Huffman teste       Slide/4Slides_Robo.pptx
 *
 * Formato do .huf:
 *   4 bytes "HUF1" | long tamanho original | short qtd simbolos |
 *   N x (1 byte simbolo + int frequencia) | bits codificados (ultimo byte completado com 0)
 */
public class Huffman {

    static class No {
        int freq, simbolo, ordem; // simbolo = -1 para no interno
        No esq, dir;

        No(int freq, int simbolo, int ordem, No esq, No dir) {
            this.freq = freq; this.simbolo = simbolo; this.ordem = ordem;
            this.esq = esq; this.dir = dir;
        }
    }

    static int[] contarFrequencias(byte[] dados) {
        int[] freq = new int[256];
        for (byte b : dados) freq[b & 0xFF]++; // & 0xFF: byte do Java tem sinal
        return freq;
    }

    static No construirArvore(int[] freq) {
        // desempate por 'ordem' deixa a arvore deterministica (igual no codificar e decodificar)
        PriorityQueue<No> fila = new PriorityQueue<>((a, b) ->
                a.freq != b.freq ? Integer.compare(a.freq, b.freq) : Integer.compare(a.ordem, b.ordem));
        for (int s = 0; s < 256; s++)
            if (freq[s] > 0) fila.add(new No(freq[s], s, s, null, null));
        int ordem = 256;
        while (fila.size() > 1) {
            No a = fila.poll(), b = fila.poll();
            fila.add(new No(a.freq + b.freq, -1, ordem++, a, b));
        }
        return fila.poll(); // null se o arquivo for vazio
    }

    static void gerarCodigos(No no, String cod, String[] tabela) {
        if (no == null) return;
        if (no.simbolo >= 0) {
            tabela[no.simbolo] = cod.isEmpty() ? "0" : cod; // arquivo com 1 unico byte distinto
            return;
        }
        gerarCodigos(no.esq, cod + "0", tabela);
        gerarCodigos(no.dir, cod + "1", tabela);
    }

    static byte[] codificar(byte[] dados) throws IOException {
        int[] freq = contarFrequencias(dados);
        String[] tabela = new String[256];
        gerarCodigos(construirArvore(freq), "", tabela);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        out.writeBytes("HUF1");
        out.writeLong(dados.length);
        int n = 0;
        for (int f : freq) if (f > 0) n++;
        out.writeShort(n);
        for (int s = 0; s < 256; s++)
            if (freq[s] > 0) { out.writeByte(s); out.writeInt(freq[s]); }

        // escreve os bits, empacotando 8 por byte
        int atual = 0, qtd = 0;
        for (byte b : dados) {
            String cod = tabela[b & 0xFF];
            for (int i = 0; i < cod.length(); i++) {
                atual = (atual << 1) | (cod.charAt(i) - '0');
                if (++qtd == 8) { out.writeByte(atual); atual = 0; qtd = 0; }
            }
        }
        if (qtd > 0) out.writeByte(atual << (8 - qtd)); // completa com zeros
        out.flush();
        return bos.toByteArray();
    }

    static byte[] decodificar(byte[] comp) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(comp));
        byte[] magic = new byte[4];
        in.readFully(magic);
        if (!new String(magic).equals("HUF1")) throw new IOException("Arquivo nao e um .huf valido");
        long tamanho = in.readLong();
        int n = in.readUnsignedShort();
        int[] freq = new int[256];
        for (int i = 0; i < n; i++) {
            int s = in.readUnsignedByte();
            freq[s] = in.readInt();
        }
        No raiz = construirArvore(freq);
        byte[] saida = new byte[(int) tamanho];
        if (raiz == null) return saida;
        if (raiz.simbolo >= 0) { // um unico simbolo
            Arrays.fill(saida, (byte) raiz.simbolo);
            return saida;
        }
        int pos = 0;
        No no = raiz;
        int b;
        while (pos < tamanho && (b = in.read()) != -1) {
            for (int i = 7; i >= 0 && pos < tamanho; i--) {
                no = ((b >> i) & 1) == 1 ? no.dir : no.esq;
                if (no.simbolo >= 0) {
                    saida[pos++] = (byte) no.simbolo;
                    no = raiz;
                }
            }
        }
        return saida;
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.out.println("Uso: java Huffman codificar|decodificar|teste entrada [saida]");
            return;
        }
        String cmd = args[0];
        Path entrada = Paths.get(args[1]);
        switch (cmd) {
            case "codificar" -> {
                Path saida = Paths.get(args.length > 2 ? args[2] : args[1] + ".huf");
                byte[] orig = Files.readAllBytes(entrada);
                byte[] comp = codificar(orig);
                Files.write(saida, comp);
                System.out.printf("%s: %d B -> %s: %d B (%.1f%% do original)%n",
                        entrada, orig.length, saida, comp.length, 100.0 * comp.length / Math.max(orig.length, 1));
            }
            case "decodificar" -> {
                Path saida = Paths.get(args.length > 2 ? args[2] : args[1] + ".decodificado");
                Files.write(saida, decodificar(Files.readAllBytes(entrada)));
                System.out.println(entrada + " -> " + saida);
            }
            case "teste" -> {
                String nome = args[1];
                int p = nome.lastIndexOf('.');
                String base = p < 0 ? nome : nome.substring(0, p), ext = p < 0 ? "" : nome.substring(p);
                Path huf = Paths.get(base + ".huf"), rec = Paths.get(base + "_decodificado" + ext);
                byte[] orig = Files.readAllBytes(entrada);
                byte[] comp = codificar(orig);
                Files.write(huf, comp);
                System.out.println("Original   : " + orig.length + " bytes");
                System.out.printf("Comprimido : %d bytes (%.1f%%) -> %s%n",
                        comp.length, 100.0 * comp.length / orig.length, huf);
                Files.write(rec, decodificar(Files.readAllBytes(huf)));
                System.out.println("Decodificado -> " + rec);
                System.out.println(Arrays.equals(orig, Files.readAllBytes(rec))
                        ? "IDENTICO ao original!" : "ERRO: arquivos diferentes!");
            }
            default -> System.out.println("Comando desconhecido: " + cmd);
        }
    }
}
