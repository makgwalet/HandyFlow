package za.co.handyflow.platform.measures.api;

import za.co.handyflow.platform.measures.application.Catalogue;
import za.co.handyflow.platform.measures.application.Figures.Figure;
import za.co.handyflow.platform.measures.application.HomePages;
import za.co.handyflow.platform.shared.Measure;

import java.time.LocalDate;
import java.util.List;

/** What the measure endpoints give. */
public final class MeasureViews {

    private MeasureViews() {}

    public record ColumnView(String name, String label, String shown) {}

    /** The definition of a measure, for people: what it asks, where it comes from, how it is counted, and whom it covers. */
    public record Definition(String key, String module, String name, String question, String source, String counted, String kind, String unit, String period, String scope, String good, String partName, boolean oldestFirst, String screen, List<ColumnView> columns) {
        static Definition of(Measure m, java.util.function.Predicate<Measure.Column> shown) {
            return new Definition(m.key, m.module, m.name, m.question(), m.source(), m.counted(), m.kind().name(), m.unit().name(), m.period().name(), m.scope().name(), m.good().name(), m.partName(), m.isOldestFirst(), m.screen(),
                    m.columns().stream().filter(shown).map(c -> new ColumnView(c.name(), c.label(), c.shown().name())).toList());
        }
    }

    public record PeriodView(String key, String label) {}

    /** @param tiles in the order of the page. @param available everything this person can put on it */
    public record Home(HomePages.From from, List<String> roles, String period, String unitId, LocalDate today, List<Figure> tiles, List<Definition> available, List<Catalogue.Unit> units, List<PeriodView> periods) {}

    public record One(Definition definition, Figure figure, String currency) {}
}
