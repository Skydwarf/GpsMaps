package com.example.gpsmaps;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.MediaScannerConnection;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.preference.PreferenceManager;
import android.provider.MediaStore;
import android.util.Log;
import android.view.MenuItem;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresPermission;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.navigation.NavigationBarView;
import com.google.android.material.navigationrail.NavigationRailView;

import org.osmdroid.config.Configuration;
import org.osmdroid.events.MapListener;
import org.osmdroid.events.ScrollEvent;
import org.osmdroid.events.ZoomEvent;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

public class MainActivity extends AppCompatActivity implements LocationListener {
    public static final String TAG = "TAG";
    private final String[] permissions = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.INTERNET
    };
    private Double latitudeD, longitudeD;
    private Criteria criteria;
    private SwipeRefreshLayout swipeRefreshLayout;
    private TextView textNetwork, textGPS, textBestProvider, textLongitude, textLatitude, textArchival;
    private MapView map;
    private MapController mapController;
    private LocationManager locationManager;
    private String bp;
    private Location location;
    private NavigationRailView navigationRail;
    private final ActivityResultLauncher<String[]> requestMultiplePermissionsLauncher =
        registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),result ->{
            if (Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_FINE_LOCATION)) || Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_COARSE_LOCATION))){
                startLocation();
            }
    });
    private final ActivityResultLauncher<String> storagePermissionLauncher =
        registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) {
                saveMap();
            }
});

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
//elementy layoutu
        swipeRefreshLayout = findViewById(R.id.swipeRefreshLayout);
        textNetwork = findViewById(R.id.textnetwork);
        textGPS = findViewById(R.id.textgps);
        textBestProvider = findViewById(R.id.bestprovider);
        textLongitude = findViewById(R.id.longitude);
        textLatitude = findViewById(R.id.latitude);
        textArchival = findViewById(R.id.archivaldata);
        criteria = new Criteria();
//location manager
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        bp = locationManager.getBestProvider(criteria, true);

        String bp = locationManager.getBestProvider(criteria, true);
        textBestProvider.setText(String.format("Best provider: %s", bp));

        if (ActivityCompat.checkSelfPermission
                (this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission
                (this, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED){
            return;
        }
        location = locationManager.getLastKnownLocation(bp);

//pokazanie połączenia
        checkStatus();
        swipeRefreshLayout.setOnRefreshListener(()->{
            checkStatus();
            startLocation();
            map.invalidate();
            swipeRefreshLayout.setRefreshing(false);
        });
        swipeRefreshLayout.setColorSchemeColors(Color.YELLOW);

//konfiguracja mapy
        map = findViewById(R.id.osm);
        Context context = getApplicationContext();
        Configuration.getInstance().load(context, PreferenceManager.getDefaultSharedPreferences(context));
        Configuration.getInstance().setUserAgentValue(getPackageName());

        map.setTileSource(TileSourceFactory.MAPNIK);

        XYTileSource cyclOSM = new XYTileSource(
                "CyclOSM",
                0, 20, 256, ".png",
                new String[]{
                        "https://a.tile-cyclosm.openstreetmap.fr/cyclosm/",
                        "https://b.tile-cyclosm.openstreetmap.fr/cyclosm/",
                        "https://c.tile-cyclosm.openstreetmap.fr/cyclosm/"
                },
                "© OpenStreetMap contributors, CyclOSM"
        );
        map.setTileSource(cyclOSM);
        map.setBuiltInZoomControls(true);
        map.setMultiTouchControls(true);

        mapController = (MapController) map.getController();
        mapController.setZoom(12);

        map.addMapListener(new MapListener() {
            @Override
            public boolean onScroll(ScrollEvent event) {
                Log.i("GPSA", "onScroll()");
                return false;
            }
            @Override
            public boolean onZoom(ZoomEvent event) {
                Log.i("GPSA", "onZoom()");
                return false;
            }
        });
//obsługa menu
        navigationRail = findViewById(R.id.navigationRail);

        navigationRail.setOnItemSelectedListener(new NavigationBarView.OnItemSelectedListener() {
            @Override
            public boolean onNavigationItemSelected(@NonNull MenuItem menuItem) {
                int itemId = menuItem.getItemId();
                if (itemId == R.id.sms){
                    sendSMS();
                } else if (itemId == R.id.share) {
                    shareLocation();
                } else if (itemId == R.id.save) {
                    saveMap();
                }
                return true;
            }
        });


        updateMap(location);
        startLocation();
        checkStatus();
    }

    @Override
    protected void onDestroy() {
        if (locationManager != null){
            locationManager.removeUpdates(this);
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (map != null) {
            map.onResume();
        }
        checkStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (map != null){
            map.onPause();
        }
    }

    @RequiresPermission(allOf = {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION})
    @Override
    public void onLocationChanged(@NonNull Location location) {
        this.location = location;
        updateMap(location);

        //Toast.makeText(this, "Location updated", Toast.LENGTH_SHORT).show();
    }
    private void startLocation(){
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestMultiplePermissionsLauncher.launch(permissions);
            return;
        }
        checkStatus();

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && locationManager.isProviderEnabled(
                LocationManager.GPS_PROVIDER)) {
            bp = LocationManager.GPS_PROVIDER;
        } else if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            bp = LocationManager.NETWORK_PROVIDER;
        } else {
            bp = null;
        }

        textBestProvider.setText(String.format("Best provider: %s", bp));

        if (bp != null) {
            locationManager.removeUpdates(this);
            locationManager.requestLocationUpdates(
                    bp,
                    1000,
                    1,
                    this
            );
            location = locationManager.getLastKnownLocation(bp);
            if (location != null) {
                updateMap(location);
            }
        }
    }
    private void updateMap(Location location){
        latitudeD = location.getLatitude();
        longitudeD = location.getLongitude();

        textLatitude.setText(String.format("Latitude: %s", latitudeD));
        textLongitude.setText(String.format("Longitude: %s", longitudeD));
        textArchival.setText(String.format("%s %s   :   %s\n", textLatitude.getText(), latitudeD, longitudeD));
        //Toast.makeText(getApplicationContext(), String.valueOf(latitudeD), Toast.LENGTH_SHORT).show();

        GeoPoint geoPoint = new GeoPoint(location.getLatitude(), location.getLongitude());
        mapController.setCenter(geoPoint);
        mapController.animateTo(geoPoint);
        addMarkerToMap(geoPoint);
    }
    public void addMarkerToMap(GeoPoint center){
        Marker marker = new Marker(map);
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        marker.setIcon(getDrawable(R.drawable.baseline_location_on_24));
        map.getOverlays().clear();
        map.getOverlays().add(marker);
        marker.setTitle("My Position");
        marker.setPosition(center);
        map.invalidate();
    }

//metody związane ze stanem działania
    public void checkStatus(){
        boolean connection = isNetworkAvailable();
        if (connection){
            textNetwork.setText("internet connect");
            textNetwork.setTextColor(Color.GREEN);
        }else {
            textNetwork.setText("no internet");
            textNetwork.setTextColor(Color.RED);
        }
        if (locationManager.isProviderEnabled(bp)){
            textGPS.setText("GPS ON");
            textGPS.setTextColor(Color.GREEN);
        }else {
            textGPS.setText("GPS OFF");
            textGPS.setTextColor(Color.RED);
        }
    }
    private boolean isNetworkAvailable() {
        ConnectivityManager connectivityManager = (ConnectivityManager)getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivityManager == null){
            return false;
        }else {
            NetworkInfo[] info = connectivityManager.getAllNetworkInfo();
            if (info != null){
                for (int i = 0; i < info.length; i++) {
                    if (info[i].getState() == NetworkInfo.State.CONNECTED){
                        return true;
                    }
                }
            }
        }
        return false;
    }
//opcje Menu
    private void saveMap() {
        if (Build.VERSION.SDK_INT <= 28 && ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }

        Bitmap bitmap = Bitmap.createBitmap(map.getWidth(), map.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        map.draw(canvas);

        String filename = "map_" + System.currentTimeMillis() + ".png";

        try {

            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues values = new ContentValues();

                values.put(MediaStore.Images.Media.DISPLAY_NAME, filename);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES);

                Uri uri = getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        values
                );

                if (uri == null) {
                    throw new Exception("Cannot create image");
                }
                try (OutputStream stream = getContentResolver().openOutputStream(uri)) {
                    if (stream == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        throw new Exception("Cannot save image");
                    }
                }
            } else {
                File directory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
                directory.mkdirs();

                File file = new File(directory, filename);
                try (FileOutputStream stream = new FileOutputStream(file)) {

                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        throw new Exception("Cannot save image");
                    }
                }

                MediaScannerConnection.scanFile(
                        this,
                        new String[]{file.getAbsolutePath()},
                        new String[]{"image/png"},
                        null
                );
            }
            Toast.makeText(this, "Map saved!", Toast.LENGTH_SHORT).show();

        } catch (Exception e) {
            Log.e("GPS", "Error saving map", e);
            Toast.makeText(this, "Error saving map",
                    Toast.LENGTH_SHORT).show();
        }
    }
    private void shareLocation() {
        String locationString = latitudeD + " : " + longitudeD;

        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, locationString);
        startActivity(Intent.createChooser(intent, "Udostępnij koordynaty"));
    }
    private void sendSMS() {
        String locationString = latitudeD + " : " + longitudeD;

        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("smsto:"));
        intent.putExtra("sms_body", locationString);
        startActivity(intent);
    }
}