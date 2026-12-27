package za.co.handyflow.platform.measures.application;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.measures.application.Figures.Figure;
import za.co.handyflow.platform.measures.application.Records.Line;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.Measure;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the screens ask for: a home page, a figure, the records behind it, a report. Each question passes through {@link Catalogue}, which knows who may see what. */
@Service
@RequiredArgsConstructor
public class MeasureDesk {

    public record Page(HomePages.Layout layout, Periods period, LocalDate today, List<Figure> figures, List<Measure> available, List<Catalogue.Unit> units) {}
    /** A period by name, or two days. @param unit a unit that the person picked, or null */
    public record Pick(String period, LocalDate from, LocalDate to, UUID unit) {}

    private final Catalogue catalogue;
    private final Figures figures;
    private final Records records;
    private final HomePages pages;
    private final Reports reports;

    public List<Measure> available(Viewer who) { return catalogue.visible(who); }

    public List<Catalogue.Unit> units(Viewer who) { return catalogue.units(who); }

    public Page home(Viewer who, String period, UUID unit) {
        catalogue.unit(who, unit);
        Periods p = Periods.of(period);
        List<Measure> visible = catalogue.visible(who);
        HomePages.Layout layout = pages.of(who, visible);
        LocalDate today = figures.today(who);
        List<Figure> tiles = layout.tiles().stream().map(catalogue::known).map(m -> figures.of(who, m, p.on(today, m.wholePrevious()), catalogue.cover(who, m, unit), Figures.AT_HOME)).toList();
        return new Page(layout, p, today, tiles, visible, catalogue.units(who));
    }

    public Figure figure(Viewer who, String key, Pick pick) {
        Measure m = catalogue.require(who, key);
        return figures.of(who, m, range(who, m, pick), catalogue.cover(who, m, catalogue.unit(who, pick.unit())));
    }

    public Measure measure(Viewer who, String key) { return catalogue.require(who, key); }

    public List<Measure.Column> columns(Viewer who, Measure m) { return Records.columns(m, who); }

    public ListPage<Line> records(Viewer who, String key, Pick pick, String part, ListRequest page) {
        Measure m = catalogue.require(who, key);
        Periods.Range r = range(who, m, pick);
        return records.page(who, m, r.from(), r.to(), catalogue.cover(who, m, catalogue.unit(who, pick.unit())), part, page);
    }

    public Reports.Report report(Viewer who, String key, Pick pick, String part) {
        Measure m = catalogue.require(who, key);
        Periods.Range r = range(who, m, pick);
        return reports.ask(who, new Reports.Wanted(key, r.from(), r.to(), r.label(), pick.unit(), part));
    }

    private Periods.Range range(Viewer who, Measure m, Pick p) {
        return p.from() != null || p.to() != null ? Periods.chosen(p.from(), p.to()) : Periods.of(p.period()).on(figures.today(who), m.wholePrevious());
    }
}
