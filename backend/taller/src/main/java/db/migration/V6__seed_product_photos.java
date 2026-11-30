package db.migration;

import cl.duoc.louaraya.common.JpegPhoto;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V6__seed_product_photos extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        String[] names = {"tapiz_aurora", "colgante_brisa", "camino_mesa", "portamacetero"};
        try (var update = context.getConnection().prepareStatement(
                "UPDATE products SET photo = ?, image_reference = ? WHERE id = ? AND photo IS NULL")) {
            for (int index = 0; index < names.length; index++) {
                int id = index + 1;
                try (var source = getClass().getResourceAsStream("/demo-photos/" + names[index] + ".jpg")) {
                    byte[] photo = JpegPhoto.read(java.util.Objects.requireNonNull(source, names[index]));
                    update.setBytes(1, photo);
                    update.setString(2, "product:" + id + ":" + JpegPhoto.digest(photo));
                    update.setInt(3, id);
                    update.executeUpdate();
                }
            }
        }
    }
}
