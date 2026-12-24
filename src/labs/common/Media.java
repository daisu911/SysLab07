package labs.common;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import javazoom.jl.player.Player;

public class Media {
    public static Path download(String line, boolean music) throws Exception {
        // отделяем адрес от пути и оставляем пробелы внутри пути
        String[] parts = line.trim().split("\\s+", 2);
        if (parts.length != 2) throw new IOException("Ожидается ссылка и путь через пробел");
        URL url = URI.create(parts[0]).toURL();
        if (!List.of("file", "http", "https").contains(url.getProtocol()))
            throw new IOException("Неподдерживаемая ссылка");
        Path target = Path.of(parts[1]);
        // заранее создаём папку для результата
        Path dir = Files.createDirectories(target.toAbsolutePath().getParent());
        URLConnection connection = url.openConnection();
        // ограничиваем время ожидания если источник не отвечает
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(15000);
        // сначала пишем во временный файл чтобы не испортить старую копию
        Path temp = Files.createTempFile(dir, "download", ".part");
        try {
            try (InputStream in = connection.getInputStream()) {
                Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
            }
            // у музыки проверяем первые байты а картинку пробуем открыть
            if (music) {
                try (InputStream stream = Files.newInputStream(temp)) {
                    byte[] h = stream.readNBytes(3);
                    if (h.length != 3 || !(new String(h, java.nio.charset.StandardCharsets.US_ASCII).equals("ID3")
                            || (h[0] == -1 && (h[1] & 0xe0) == 0xe0)))
                        throw new IOException("Не найден заголовок MP3");
                }
            } else if (ImageIO.read(temp.toFile()) == null) {
                throw new IOException("Некорректное изображение");
            }
            // только после проверки переносим файл на нужное место
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Скачано: " + target + " (" + Files.size(target) + " байт)");
            return target;
        } finally {
            // после ошибки удаляем недописанный файл
            Files.deleteIfExists(temp);
        }
    }

    public static void play(Path file) throws Exception {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            // передаём проигрывателю открытый файл
            Player player = new Player(in);
            try {
                System.out.println("Воспроизведение " + file.getFileName());
                player.play();
            } finally {
                // закрываем проигрыватель даже при ошибке
                player.close();
            }
        }
    }

    // этот метод запускается отдельно когда из меню открывают один файл
    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[1]);
        if (args[0].equals("music")) play(file);
        else {
            var image = ImageIO.read(file.toFile());
            // показываем картинку в отдельном окне
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                    new ImageIcon(image), file.getFileName().toString(), JOptionPane.PLAIN_MESSAGE));
        }
    }

    public static void menu(boolean music, String[] args) {
        menu(music, args, new BufferedReader(new InputStreamReader(System.in)));
    }

    public static void menu(boolean music, String[] args, BufferedReader reader) {
        try {
            // выбираем список для музыки или картинок
            String type = music ? "music" : "images";
            List<String> rows = Files.readAllLines(Path.of("data/" + type + ".txt"));
            System.out.println("1 — скачать все файлы");
            for (int i = 0; i < rows.size(); i++)
                System.out.println((i + 2) + " — скачать и открыть " + rows.get(i).split("\\s+", 2)[0]);
            // берём выбор из команды запуска или с клавиатуры
            int choice = args.length == 0 ? Integer.parseInt(reader.readLine().trim())
                    : Integer.parseInt(args[0]);
            if (choice < 1 || choice > rows.size() + 1) throw new IOException("Неверный номер");
            // единица означает загрузку всего списка
            if (choice == 1) {
                int count = 0;
                for (String row : rows) {
                    try {
                        download(row, music);
                        // считаем только удачные загрузки
                        count++;
                    } catch (Exception e) {
                        System.err.println("Ошибка загрузки: " + e.getMessage());
                    }
                }
                System.out.println("Успешно скачано: " + count);
            } else {
                // вычитаем два потому что первый файл в меню идёт под номером два
                Path file = download(rows.get(choice - 2), music);
                // запускаем отдельную программу для просмотра или прослушивания
                Process child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "-cp", System.getProperty("java.class.path"), Media.class.getName(),
                        type, file.toString()).inheritIO().start();
                ProcessHandle self = ProcessHandle.current();
                System.out.printf("PID программы %d, дочерних процессов %d%n", self.pid(), self.children().count());
                System.out.println("PID просмотрщика: " + child.pid() + ", активен: " + child.isAlive());
                // ждём закрытия программы и выводим код завершения
                System.out.println("Код завершения: " + child.waitFor());
            }
        } catch (Exception e) {
            System.err.println("Ошибка: " + e.getMessage());
        }
    }
}

