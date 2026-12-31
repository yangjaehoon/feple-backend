package com.feple.feple_backend.artist.song.repository;

import com.feple.feple_backend.artist.song.entity.ArtistFestivalSong;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ArtistFestivalSongRepository extends JpaRepository<ArtistFestivalSong, Long> {

    @Query("SELECT afs FROM ArtistFestivalSong afs WHERE afs.artistFestival.id = :artistFestivalId")
    List<ArtistFestivalSong> findByArtistFestivalId(@Param("artistFestivalId") Long artistFestivalId);

    @Query("SELECT COUNT(afs) > 0 FROM ArtistFestivalSong afs WHERE afs.artistFestival.id = :artistFestivalId")
    boolean existsByArtistFestivalId(@Param("artistFestivalId") Long artistFestivalId);

    // 휴지통 페스티벌은 센다·보여 주지 않는다 — 곡 옆 횟수와 "이 곡을 부른 페스티벌" 목록이 같은 기준이어야 한다
    @Query("SELECT afs.song.id, COUNT(afs) FROM ArtistFestivalSong afs WHERE afs.song.artist.id = :artistId"
            + " AND afs.artistFestival.festival.deletedAt IS NULL GROUP BY afs.song.id")
    List<Object[]> countGroupedBySongForArtist(@Param("artistId") Long artistId);

    @Query("SELECT afs.song.id, COUNT(afs) FROM ArtistFestivalSong afs WHERE afs.song.artist.id IN :artistIds"
            + " AND afs.artistFestival.festival.deletedAt IS NULL GROUP BY afs.song.id")
    List<Object[]> countGroupedBySongForArtists(@Param("artistIds") List<Long> artistIds);

    @Query("SELECT afs FROM ArtistFestivalSong afs JOIN FETCH afs.artistFestival af JOIN FETCH af.festival f"
            + " WHERE afs.song.id = :songId AND f.deletedAt IS NULL")
    List<ArtistFestivalSong> findBySongIdWithFestival(@Param("songId") Long songId);

    @Query("SELECT afs FROM ArtistFestivalSong afs JOIN FETCH afs.song JOIN FETCH afs.artistFestival af JOIN FETCH af.artist WHERE af.festival.id = :festivalId ORDER BY af.lineupOrder ASC")
    List<ArtistFestivalSong> findByFestivalIdWithDetails(@Param("festivalId") Long festivalId);

    @Query("SELECT afs.artistFestival.id, COUNT(afs) FROM ArtistFestivalSong afs WHERE afs.artistFestival.id IN :afIds GROUP BY afs.artistFestival.id")
    List<Object[]> countGroupedByArtistFestivalIds(@Param("afIds") List<Long> afIds);

    @Modifying
    @Transactional
    @Query("DELETE FROM ArtistFestivalSong afs WHERE afs.artistFestival.id = :artistFestivalId")
    void deleteByArtistFestivalId(@Param("artistFestivalId") Long artistFestivalId);

    @Query("SELECT COUNT(afs) FROM ArtistFestivalSong afs WHERE afs.artistFestival.festival.id = :festivalId")
    long countByFestivalId(@Param("festivalId") Long festivalId);

    @Query("SELECT COUNT(afs) FROM ArtistFestivalSong afs WHERE afs.artistFestival.id = :artistFestivalId")
    long countByArtistFestivalId(@Param("artistFestivalId") Long artistFestivalId);
}
