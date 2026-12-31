package com.hotclick.scheduler;

import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifica la zona horaria y el escalonamiento de los @Scheduled(cron) del repo. */
class SchedulerCronZoneTest {

    private record CronJob(String job, String expression, String zone) {}

    private List<CronJob> cronJobs() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(Object.class));
        List<CronJob> jobs = new ArrayList<>();
        for (var bd : scanner.findCandidateComponents("com.hotclick")) {
            Class<?> c;
            try { c = ClassUtils.forName(bd.getBeanClassName(), getClass().getClassLoader()); }
            catch (Throwable t) { continue; }
            Method[] methods;
            try { methods = c.getDeclaredMethods(); }
            catch (Throwable t) { continue; }
            for (Method m : methods) {
                Scheduled s = m.getAnnotation(Scheduled.class);
                if (s == null || s.cron().isBlank()) continue;
                jobs.add(new CronJob(c.getSimpleName() + "." + m.getName(),
                        resolve(s.cron()), resolve(s.zone())));
            }
        }
        return jobs;
    }

    private static String resolve(String value) {
        if (value == null || !value.startsWith("${") || !value.endsWith("}")) return value;
        int sep = value.indexOf(':');
        return sep > 0 ? value.substring(sep + 1, value.length() - 1) : value;
    }

    @Test
    void todosLosCronsUsanLaZonaDeCostaRica() throws Exception {
        List<CronJob> jobs = cronJobs();
        assertThat(jobs).as("debe encontrar los @Scheduled(cron) del repo").hasSizeGreaterThan(10);
        List<String> malos = jobs.stream()
                .filter(j -> !Constants.ZONA_CR_ID.equals(j.zone()))
                .map(j -> j.job() + " zone=" + j.zone())
                .toList();
        assertThat(malos).as("crons sin zone=America/Costa_Rica").isEmpty();
    }

    @Test
    void ningunParDeCronsDiariosCoincideEnHoraYMinuto() throws Exception {
        Map<String, List<String>> porHoraMinuto = new LinkedHashMap<>();
        for (CronJob job : cronJobs()) {
            String[] p = job.expression().trim().split("\\s+");
            if (p.length != 6) continue;
            if (!p[0].matches("\\d+") || !p[1].matches("\\d+") || !p[2].matches("\\d+")) continue;
            if (!"*".equals(p[3]) || !"*".equals(p[4]) || !"*".equals(p[5])) continue;
            String hora = String.format("%02d:%02d", Integer.parseInt(p[2]), Integer.parseInt(p[1]));
            porHoraMinuto.computeIfAbsent(hora, k -> new ArrayList<>()).add(job.job());
        }
        List<String> choques = porHoraMinuto.entrySet().stream()
                .filter(e -> e.getValue().size() > 1)
                .map(e -> e.getKey() + " " + e.getValue())
                .toList();
        assertThat(choques).as("crons diarios a la misma hora").isEmpty();
    }
}
